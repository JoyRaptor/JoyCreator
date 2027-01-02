package cc.joycreator.joybrush.android

import android.app.Activity
import cc.joycreator.joybrush.android.board.BoardRuntimeController
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import cc.joycreator.joybrush.android.chrome.BitmapPreviewCodec
import cc.joycreator.joybrush.android.chrome.BrushDrawerView
import cc.joycreator.joybrush.android.chrome.BrushPreviewCache
import cc.joycreator.joybrush.android.chrome.PreviewMaker
import cc.joycreator.joybrush.android.chrome.PreviewSource
import cc.joycreator.joybrush.android.chrome.UnibrushHostController
import cc.joycreator.joybrush.android.chrome.UnibrushActivation
import cc.joycreator.joybrush.androidkit.UnibrushCanvasPort
import cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest
import cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.ColourPairView
import cc.joycreator.joybrush.android.chrome.GuideHistory
import cc.joycreator.joybrush.android.chrome.GuideOverlayView
import cc.joycreator.joybrush.android.chrome.PaperTiltController
import cc.joycreator.joybrush.android.chrome.TiltPadView
import cc.joycreator.joybrush.android.chrome.JbIcon
import cc.joycreator.joybrush.android.chrome.PaperSheetView
import cc.joycreator.joybrush.android.chrome.PreviewCancel
import cc.joycreator.joybrush.androidkit.io.PaperResources
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.paper.PaperPreviews
import cc.joycreator.joybrush.core.paper.PaperState
import kotlinx.serialization.json.Json
import cc.joycreator.joybrush.android.chrome.LayerColumnView
import cc.joycreator.joybrush.android.chrome.Popovers
import cc.joycreator.joybrush.android.chrome.ReferenceView
import cc.joycreator.joybrush.android.chrome.SymmetryWidgetView
import cc.joycreator.joybrush.android.chrome.ToolStripView
import cc.joycreator.joybrush.android.select.CanvasSelectionHost
import cc.joycreator.joybrush.android.select.HostUi
import cc.joycreator.joybrush.android.select.JbHostCanvas
import cc.joycreator.joybrush.android.select.LineBrushes
import cc.joycreator.joybrush.android.select.LineSelectionClipboard
import cc.joycreator.joybrush.android.select.SelectLayerMenu
import cc.joycreator.joybrush.android.select.SelectController
import cc.joycreator.joybrush.android.select.SelectionSync
import cc.joycreator.joybrush.core.input.PenAction
import cc.joycreator.joybrush.core.input.PenButton
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.android.chrome.TopButton
import cc.joycreator.joybrush.android.chrome.BrushSettingsView
import cc.joycreator.joybrush.android.chrome.ValueHud
import cc.joycreator.joybrush.android.chrome.ZoomReadoutView
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.gl.maskStoreId
import cc.joycreator.joybrush.androidkit.diag.PenDiagnosticsView
import cc.joycreator.joybrush.androidkit.io.JB_MIMETYPE
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbArchiveException
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.io.DrawingHistory
import cc.joycreator.joybrush.androidkit.io.DrawingRecovery
import cc.joycreator.joybrush.androidkit.io.StagedDrawing
import cc.joycreator.joybrush.androidkit.io.CanvasPng
import cc.joycreator.joybrush.androidkit.lab.BrushHotReload
import cc.joycreator.joybrush.androidkit.tools.Eyedropper
import cc.joycreator.joybrush.androidkit.tools.EyedropperRingView
import com.fadcam.ui.faditor.tools.ColorPickerDialog
import com.fadcam.ui.faditor.tools.ColorWheelView
import com.fadcam.ui.faditor.tools.ColorRecents
import com.fadcam.ui.faditor.tools.RecentColorsBar
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.chrome.BrushShelf
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.GuideSettings
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.layers.BlendNames
import cc.joycreator.joybrush.core.layers.LayerBudget
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.chrome.IconContrast
import cc.joycreator.joybrush.core.chrome.StripPlacement
import cc.joycreator.joybrush.core.chrome.ToolMemory
import cc.joycreator.joybrush.core.chrome.ToolSlot
import cc.joycreator.joybrush.core.chrome.TuftTestSheet
import cc.joycreator.joybrush.core.chrome.BrushPreviewStrokes
import cc.joycreator.joybrush.core.chrome.BrushTuning
import cc.joycreator.joybrush.core.io.SaveQueue
import cc.joycreator.joybrush.core.tool.SizeOpacityDrag
import cc.joycreator.joybrush.core.io.SaveReason
import cc.joycreator.joybrush.core.io.SaveTarget
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

// 10% and 12% white, the spec's overlay colours. Both literals fit in an Int.
private const val OVERLAY_FILL = 0x1AFFFFFF
private const val OVERLAY_RING = 0x1FFFFFFF
private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
/** TAB-1 K10: the brush panel stands open from this window width (the tablet either way up), 360 dp wide, beside the rail. */
private const val BRUSH_DOCK_FROM_DP = 840
private const val BRUSH_DOCK_DP = 360
private const val BRUSH_DOCK_RAIL_GAP = 52
private const val BRUSH_SETTINGS_DOCK_DP = 420
/** TAB-1 K11: the drawing steps aside for the standing panels instead of lying under them (off = as before). */
private const val PREF_PAPER_ASIDE = "tab1_paper_aside"

// JB-0.08b. The working file and its folder are the spec's decisions (1) and (3).
private const val WORKING_DIR = "joybrush"
private const val WORKING_FILE = "current.joybrush"

/**
 * The "Save a copy" staging file in `cacheDir` (R11). A SAF `Uri` has no rename, so the copy is
 * built here in full and only then streamed to the place the person chose. Deleted in a `finally`,
 * so a failure cannot leave a whole drawing sitting in the cache.
 */
private const val COPY_TEMP = "joybrush-copy.tmp"

/** Autosave this long after the last stroke (spec decision 2). */
/**
 * How long after the last change the working file is saved, and how often while the person keeps painting. Until
 * 2026-11-16 these were 30 s and 60 s: what a crash, a dead battery or lost graphics could cost. A save then read the
 * whole drawing back and compressed all of it (0.45 s of waiting pen and 9 s of writing on a full page, Note 9); since
 * JBX-36 it reads and writes what changed (about 0.13 s and 1 s), so it can come twice as often for less waiting in all.
 */
private const val AUTOSAVE_AFTER_MS = 15_000L
/** Long enough to read how the export ended. */
private const val LEAVE_AFTER_EXPORT_MS = 2_000L
/** ext4 hands a deleted file's room back at its next journal commit, five seconds or so away. */
private val RESERVE_WAITS_MS = longArrayOf(300L, 3_000L, 6_000L, 8_000L)
private const val AUTOSAVE_WHILE_PAINTING_MS = 30_000L

/**
 * How long the GL thread is left running waiting for a snapshot at the end of the screen, before
 * the view is paused anyway. See [JoyBrushActivity.onPause] for why it is not paused immediately.
 */
private const val PAUSE_FALLBACK_MS = 2_000L

/**
 * How long a save waits for the GL thread to hand over the drawing. A GL thread that never
 * answers (paused, or gone) would otherwise leave the save queue "busy" for ever, and every save
 * behind it would silently never happen. Past this the save is reported as failed and the idle
 * timer asks again. A late readback is ignored; once writing starts, the snapshot watchdog stops.
 */
private const val SNAPSHOT_TIMEOUT_MS = 15_000L

private const val REQUEST_OPEN = 4101
private const val REQUEST_SAVE_COPY = 4102
private const val REQUEST_REFERENCE = 4103
private const val REQUEST_EXPORT_PNG = 4104
private const val REQUEST_BOARD_EXPORT = 4105
/** EVD-i: the microphone, asked for before a screen recording (a permission request, not an activity result). */
private const val REQ_RECORD_SOUND = 4106
/** DAY-2: a photo taken for this drawing. */
private const val REQ_CAMERA = 4107
private const val REQUEST_CAMERA_SHOT = 4134
/** EVD-a / EVD-e: "Bring in pictures…" (several at once). */
private const val REQUEST_IMPORT_PICTURES = 4132
/** Where to put an export the Joy Creator folder would not take. */
private const val REQUEST_SAVE_STAGED = 4133
private const val PREF_EXPORT_PAPER = "export_paper"
private const val PREF_NEW_PAPER = "new_drawing_paper"

// JB-2.01: where the chrome remembers itself between visits — the strip's place, each tool's brush and size, the
// pinned reference picture.
internal const val CHROME_PREFS = "joybrush_chrome"
private const val PREF_STRIP = "strip"
private const val PREF_TOOLS = "tools"
/** GOTO-a: the paint bucket's settings ([cc.joycreator.joybrush.android.fill.BucketSettings.encode]). */
private const val PREF_BUCKET = "bucket_settings"
private const val PREF_CLONE = "clone_settings"
/** Every brush's slider positions (BrushTuning), laid over the brush file whenever it is picked. */
private const val PREF_TUNING = "brush_tuning"
/** How long the live preview waits after a slider move before it redraws, ms (a drag sends a move per frame). */
private const val PREVIEW_DEBOUNCE_MS = 40L
/** The first tuning format (tuft brushes only). Read once, carried into [PREF_TUNING], then removed. */
private const val PREF_TUFT = "tuft_tuning"
private const val PREF_REF_URI = "reference_uri"
private const val PREF_REF_PLACE = "reference_place"
private const val PREF_REF_SHOWN = "reference_shown"
private const val PREF_LAYERS_OPEN = "layers_open"
/** M5.6 (owner 2026-10-11): the tilt pad on screen, and tipping the paper with the phone. Both off until chosen. */
private const val PREF_TILT_PAD = "tilt_pad"
private const val PREF_TILT_PHONE = "tilt_phone"
/** W1-P030/P031: what the pen's side button and remote button do (PenTricksSettings, five slots). */
private const val KIDS_HOLD_MS = 2000L
private const val KIDS_HINT = "To leave Kids, hold this down for two seconds."
/** UI-JBRAND: the tilt pad's mode, "phone" (the start) or "manual". */
private const val PREF_TILT_PAD_MODE = "tilt_pad_mode"
/** What "Tilt with phone" takes as level: "flat" (lying on a table; the default since 2026-11-11) or "hold" (how it was held). */
private const val PREF_TILT_LEVEL = "tilt_level"

/** JB-2.12, Lead ruling R49: the guides are remembered by the app, never by the drawing. */
private const val PREF_GUIDES = "guides"

/** LAYER_OPS L6: what Flatten does with hidden layers: "ask" (default), "keep" or "discard". */
private const val PREF_FLATTEN_HIDDEN = "joybrush.flattenHidden"
private const val PREF_WATER_TEST = "joybrush.waterTest"
private const val PREF_FAST_WATER = "joybrush.fastWater"
private const val PREF_FAST_PAINT = "joybrush.fastPaint"
private const val PREF_QUICK_TILT = "joybrush.quickTilt"
private const val PREF_COARSE_RUN = "joybrush.coarseRun"
private const val PREF_WATER_SPEED = "joybrush.waterSpeed"
/** Wet watercolour on the wet sheet (WET_SHEET_20261110.md) or in the layer's tiles (the old way, one tap away). */
private const val PREF_WET_SHEET = "joybrush.wetSheet"
private const val DEFAULT_WET_SHEET = true
/** How uneven a quick watercolour wash is laid on the wet sheet: "even", "little" (default) or "wavy". */
private const val PREF_WASH_WAVE = "joybrush.washWave"
/** How strongly the paper's grain shows in a wet-sheet wash: "none", "half" (default, the owner 2026-11-11) or "full". */
private const val PREF_WASH_GRAIN = "joybrush.washGrain"
/** Watercolour is drawn into thirsty paper along its fibres (PaperFibres): "off" (default: the water as before), "on" or "strong". */
private const val PREF_PAPER_FIBRES = "joybrush.paperFibres"
/** How much a loaded brush lifts of a wash it goes back over: "hardly", "little" (default), "more" or "full" (as before 11-10). */
private const val PREF_WASH_LIFT = "joybrush.washLift"
/** The paint engine for pencil, watercolour and oil: "atlas" (the whole layer) or "window" (the old 1024 px patch). */
private const val PREF_PAINT_ENGINE = "joybrush.paintEngine"
/** What a person who never chose gets: the atlas since 10-21 (water jobs, the whole layer); the old window one tap away. */
private const val DEFAULT_PAINT_ENGINE = "atlas"
// Export (LAYER_OPS §6): the last choices, so the next export is one tap.
private const val PREF_EXPORT_WHOLE = "joybrush.exportWhole"
private const val PREF_EXPORT_LAYERED = "joybrush.exportLayered"
// A fresh key: the older "export_paper" may hold a value of another type from an earlier build.
private const val PREF_EXPORT_WITH_PAPER = "joybrush.exportPaper"
/** + drawing id: "on"/"off" once the person has chosen the paper for Studio by hand (StudioPaper.onPaper). */
internal const val PREF_STUDIO_PAPER_PICK = "joybrush.studioPaper."
/** EVD-f: exports go straight into the Joy Creator folder (true, the default) or to a place chosen each time. */
private const val PREF_TIMELAPSE = "keep_timelapse"
        const val PREF_EXPORT_TO_FOLDER = "joybrush.exportToFolder"

/** Layer thumbnails are re-drawn this long after the last change, so a burst of strokes costs one refresh. */
private const val THUMBS_AFTER_MS = 250L

/** The top bar's height plus its margin: the strip never slides under it. */
private const val TOP_RESERVE_DP = 54f

/** A reference picture is decoded no bigger than this on its long side: a pinned picture never needs more. */
private const val REFERENCE_MAX_PX = 1600
/** An export the folder refused after its screen had closed, still to be saved somewhere. */
private const val PREF_STAGED = "staged_to_save"

/** How often, at most, the top icons re-read the picture behind them while it moves. */
private const val ICON_CHECK_MS = 120L

/** The icons read a GRID × GRID square of points each. */
private const val GRID = 3

/** The small colour wheel beside the strip, dp across. */
private const val WHEEL_DP = 176

/** The brush size slider runs 0..SIZE_STEPS on a log scale from the smallest brush to the largest. */
private const val SIZE_STEPS = 1000
/** SEL-c (H4): a brush stroke landing inside a paint selection paints inside it, and the selection stays (D12). */
private const val PAINT_CLIP_WIRED = true
/**
 * The shipped line erasers, with what each takes: Whole lines (brushes/lineeraser), Trim to crossing (brushes/trimeraser,
 * Concepts' slice), Part of a line (brushes/parteraser) and Slice (brushes/sliceeraser, DRG-d: the eraser at width 0, JB-5.20e
 * D24, cuts each line where it crosses and nothing goes). With one in the hand, StrokeEraserTool takes the stroke.
 */
private val LINE_ERASERS = mapOf(
    "joybrush.eraser.lines" to cc.joycreator.joybrush.core.vector.InkEraseMode.WHOLE_STROKE,
    "joybrush.eraser.trim" to cc.joycreator.joybrush.core.vector.InkEraseMode.TO_INTERSECTION,
    "joybrush.eraser.part" to cc.joycreator.joybrush.core.vector.InkEraseMode.PARTIAL,
    "joybrush.eraser.slice" to cc.joycreator.joybrush.core.vector.InkEraseMode.SLICE,
)

/** What "Open…" accepts: a Joy Brush drawing, and the two types a provider gives one it does not know. */
private val OPENABLE_TYPES = arrayOf(JB_MIMETYPE, "application/zip", "application/octet-stream")
/** Something to say once the drawing this Intent names is open. */
private const val EXTRA_OPEN_NOTE = "cc.joycreator.joybrush.extra.OPEN_NOTE"

/**
 * ONE writer thread, shared by every instance of the screen.
 *
 * Two would fight over the same working file's `.tmp`, and an executor that is ever shut down turns
 * a snapshot that lands late (after onDestroy) into a `RejectedExecutionException` on the UI thread.
 * An idle thread costs nothing on a phone, and the process ends with the app.
 */
private val fileIo = Executors.newSingleThreadExecutor()
// A drawing's Library pictures, never on the thread that saves and opens drawings (16 s on the Note 9).
private val pictureIo = Executors.newSingleThreadExecutor()
/**
 * The pinned reference photo is read here, never on [fileIo]: a photo that lives only in the cloud takes as long as the
 * network likes, and on the save thread it held up opening the drawing and every save behind it (bug hunt C7, 2026-11-15).
 */
private val referenceIo = Executors.newSingleThreadExecutor()
private val workingSaves = WorkingSaveBarrier()

/**
 * The Joy Brush screen (JB-0.05): a [JbCanvasView] filling the window, with the compact chrome
 * of JB-2.01 over it — a top bar, a movable tool strip, one panel at a time, and a pinned
 * reference picture.
 *
 * Nothing about input lives here. The pen, palm rejection, smoothing and the GPU renderer all
 * belong to JbCanvasView; this Activity only hosts it, keeps the screen awake, and wires the
 * chrome to the view's public surface (brush preset, colour, smoothing, undo, redo, clear).
 *
 * Save and open (JB-0.08b) live here too, and only here: the view turns the canvas into a
 * [JbContents] on the GL thread and puts one back, and this Activity owns every path to disk —
 * the working file, "Save a copy…" and "Open…". Three rules run through all of it. A save goes
 * through `JbArchive.save`, which writes a temporary file and only then moves it into place, so a
 * save that fails leaves the drawing the person already had exactly where it was. Nothing is ever
 * written on the UI or GL thread. And a file that cannot be shown in full is refused out loud
 * rather than opened in part.
 */
open class JoyBrushActivity : Activity() {

    private lateinit var canvas: JbCanvasView
    /** A real stroke since the last pause (BOT5-d: leaving after drawing reports [JoyBrushEvents.drew]). */
    private var drewThisVisit = false
    private var inFront = false
    /** Arrived while this screen was not in front (screen off, another app over it); done when it is. */
    private val whenInFront = ArrayList<() -> Unit>()
    /** An export the folder refused, waiting for the person to say where it goes instead. */
    private var stagedToSave: String? = null
    /**
     * LOB-blank: something was done to this drawing, or it was opened for a purpose (a board, a guide, Studio's picture).
     * Only a NEW drawing nobody touched is not kept, so anything unsure sets this; it is never set back.
     */
    @Volatile private var touched = false
    /** SEL-i: a stroke of realistic paint ended inside a paint selection; its paint is lifted again once the water lets go. */
    private var reliftWhenMediaLetsGo = false

    /**
     * The brush drawer's pictures, drawn by the engines on the canvas's GL thread and kept per brush version in memory and in
     * `cacheDir/brush_previews`. One for the screen, so a second open of the drawer finds them already made.
     */
    private val brushPreviews: BrushPreviewCache<Bitmap> by lazy {
        BrushPreviewCache(
            dir = File(cacheDir, "brush_previews"),
            maker = object : PreviewMaker<Bitmap> {
                override fun make(preset: BrushPreset, width: Int, height: Int, style: BrushPreviewStyle,
                                  done: (Bitmap?) -> Unit): PreviewCancel {
                    // Historical SAM path stays available for callers without modern context.
                    val ticket = canvas.renderBrushPreview(preset, width, height, style, done)
                    return PreviewCancel { ticket.cancel() }
                }
                override fun make(snapshot: BrushPreviewRequest, done: (Bitmap?) -> Unit): PreviewCancel {
                    // The cache key already owns this exact snapshot; no later provider/policy lookup.
                    val port = (canvas as Any) as? UnibrushCanvasPort
                    val ticket = if (port != null) {
                        unibrush?.previewStarted(snapshot)
                        port.renderBrushPreview(snapshot, { unibrush?.previewRetired(snapshot) }, done)
                    } else {
                        check(!snapshot.requiresResourceAwareMaker) { "This canvas does not have the integrated Unibrush resource renderer" }
                        canvas.renderBrushPreview(snapshot.preset, snapshot.width, snapshot.height, snapshot.style, done)
                    }
                    return PreviewCancel { ticket.cancel() }
                }
            },
            codec = BitmapPreviewCodec,
            ui = BitmapPreviewCodec.uiThread(),
            io = BitmapPreviewCodec.ioThread(),
        )
    }
    private lateinit var undoBtn: TopButton
    private lateinit var redoBtn: TopButton

    // JB-2.01: the compact chrome. The strip carries the tools, size, colour and opacity; the top bar the rest; one panel
    // at a time opens beside what was tapped.
    private lateinit var kit: ChromeKit
    private lateinit var strip: ToolStripView
    private lateinit var topBar: LinearLayout
    private lateinit var hairline: View
    private lateinit var popovers: Popovers
    private lateinit var hud: ValueHud
    private lateinit var zoomReadout: ZoomReadoutView
    private lateinit var reference: ReferenceView
    private lateinit var pinBtn: TopButton
    private lateinit var joybotBtn: TopButton
    private lateinit var layersBtn: TopButton
    private lateinit var guidesBtn: TopButton
    private lateinit var guideOverlay: GuideOverlayView
    private lateinit var symmetryWidget: SymmetryWidgetView
    private lateinit var tiltPad: TiltPadView
    private lateinit var paperTilt: PaperTiltController
    private lateinit var guideDone: TextView
    private var guides = GuideSettings.NONE

    private var paperPickerRevert: (() -> Unit)? = null
    private var paperSheet: PaperSheetView? = null
    @Volatile private var paperPreviewRevision = 0L
    private val paperPreviewWorker = Executors.newSingleThreadExecutor()
    private var previewPaperRequest: cc.joycreator.joybrush.core.paper.ResolvedPaper? = null
    private var previewPaperMaterial: PaperResources.Loaded? = null
    private val paperPreviews = PaperPreviews(render = { p, r ->
        val loaded = PaperResources.update(p,previewPaperRequest,previewPaperMaterial)
        previewPaperRequest = p; previewPaperMaterial = loaded
        loaded.render(r)
    })
    private lateinit var column: LayerColumnView
    private var columnOpen = false
    private var thumbsPending = false
    private val topButtons = ArrayList<TopButton>()
    private var iconsInked = false
    private var iconCheckPending = false
    private var iconBackdropGeneration = 0L
    private lateinit var overlaysView: FrameLayout
    private lateinit var boardOverlay: FrameLayout
    private var boardController: BoardRuntimeController? = null
    private var docBoardsRef: cc.joycreator.joybrush.android.board.DocBoardRuntime? = null
    private var boardThumbnailRevision = 0L
    private lateinit var prefs: SharedPreferences
    private var placement = StripPlacement.DEFAULT
    private var chromeShown = true

    // JB-2.03a / D.02c: the recent-colours bar (now the strip's hair) and the eyedropper's ring.
    private lateinit var recentBar: RecentColorsBar
    private lateinit var ring: EyedropperRingView
    private val erasing: Boolean get() = tools.active == ToolSlot.ERASER

    // JB-1.05b: the shipped brush files. Each tool in the strip remembers its own brush, size and opacity (JB-2.01), and
    // the view draws with the one in the hand — the hard-coded round brush is only reached by an empty library.
    private val shippedBrushes: List<BrushPreset> = BrushLibrary.builtIn().filterNot {
        it.extensions["unibrush.family"] in setOf("builtin", "user")
    }
    private var brushes: List<BrushPreset> = shippedBrushes
    /** The library the Unibrush controller last published (null: it has not started), before the folder's brushes. */
    private var catalogBrushes: List<BrushPreset>? = null
    /** BRUSH-IMPORT: brushes the person brought in, kept in their folder's Supplies/Brushes. */
    private val brushImports = cc.joycreator.joybrush.android.library.BrushImportFlow(this,
        changed = { rebuildBrushList(); restoreImportedTool(); applyLateTool() }, say = { toast(it) },
        offer = { text, button, run -> cc.joycreator.joybrush.android.chrome.JbPopups.note(this, text, action = button, onAction = Runnable(run)) },
        arrived = { showArrivedBrushes() }, takenBack = { reshowBrushes() })
    /** BRA-1: a stroke was started since the last import was asked for, so what came in does not open over the work. */
    private var paintedSinceImport = false
    /**
     * The tools as saved when the screen opened, kept until the folder's brushes are in: a tool holding one of them
     * is restored then. Until that moment the saved tools are not written over, so a slow folder never loses the
     * person's pick.
     */
    private var toolsAtStart: String? = null
    private val importsPending: Boolean
        get() = !brushImports.loaded && toolsAtStart?.contains(cc.joycreator.joybrush.android.library.SuppliesBrushes.ID_PREFIX) == true
    private var unibrush: UnibrushHostController? = null
    private var catalogToolsPending = false
    private var restoreCatalogTools = true
    private var pendingCatalogTools: String? = null
    private var tools = ToolMemory.defaults(brushes)

    /** Each brush's slider positions, by brush id (BrushTuning). Empty until the owner moves one. */
    private var tuning: Map<String, Map<String, Float>> = emptyMap()

    /** The brushes as the owner has tuned them: what the drawer shows and what the canvas draws with. */
    private fun tunedBrushes(): List<BrushPreset> = brushes.map { BrushTuning.apply(it, tuning) }

    /** W1-P030/P031: the pen's side button and remote button (pure rules in core, events in androidkit; this is the wiring). */
    private var penTricks: cc.joycreator.joybrush.core.input.PenTricksSettings? = null
    private fun penTricksNow(): cc.joycreator.joybrush.core.input.PenTricksSettings =
        penTricks ?: cc.joycreator.joybrush.core.input.PenTricksSettings.decode(fingerModes.settings.penButtons).also { penTricks = it }

    /** JB-FINGERS: what fingers and the pen's buttons do, as the mode the person is in. */
    private val fingerModes by lazy {
        val own = getSharedPreferences("joybrush_select", MODE_PRIVATE)
        cc.joycreator.joybrush.android.fingers.FingerModesHost(prefs, fingerScreen,
            if (benchMode) null else cc.joycreator.joybrush.android.fingers.FingerModesFile { com.fadcam.joyfolder.android.JoyFolderHome.open(this) },
            { com.fadcam.joyfolder.android.JoyFolderHome.io().execute(it) }, { r -> runOnUiThread { if (!destroyed) r.run() } },
            if (own.contains("finger_selects")) own.getBoolean("finger_selects", false) else null)
    }

    private val fingerScreen = object : cc.joycreator.joybrush.android.fingers.FingerModesHost.Screen {
        override val density get() = resources.displayMetrics.density
        override fun apply(modes: cc.joycreator.joybrush.core.input.FingerModes) {
            penTricks = null
            canvas.fingerSettings = modes.settings
            selection?.fingers(modes.settings)
            // The Undo and Redo buttons name the taps that do the same, as they are now.
            kit.label(undoBtn, "Undo" + tapFor(modes.settings, cc.joycreator.joybrush.core.input.FingerJob.UNDO))
            kit.label(redoBtn, "Redo" + tapFor(modes.settings, cc.joycreator.joybrush.core.input.FingerJob.REDO))
            kidsPill?.visibility = if (modes.settings.everyFingerPaints) View.VISIBLE else View.GONE
            startLineAllowed()
        }
        override fun say(words: String, action: String?, onAction: (() -> Unit)?) =
            cc.joycreator.joybrush.android.chrome.JbPopups.note(this@JoyBrushActivity, words, action = action, onAction = onAction?.let { Runnable(it) })
        override fun undo() = canvas.undo()
        override fun redo() = canvas.redo()
        override fun canUndo() = guideHistory.canUndo(canvasCanUndo)
        override fun canRedo() = guideHistory.canRedo(canvasCanRedo)
        override fun lastColour() = runPenTrick(cc.joycreator.joybrush.core.input.PenTrick.NEXT_COLOUR)
        override fun lastTool() = takeLastTool()
        override fun wholePage() {
            if (!wholePageShows() || !wholePageBack()) showWholePage()
        }
        override fun size() = tools.current?.sizePx
        override fun sizeTo(px: Float, done: Boolean) {
            tools = tools.withSize(px)
            if (done) { hud.hide(); applyTool() } else { hud.showSize(tools.current?.sizePx ?: px, canvas.view.zoom); showStripValues() }
        }
        private fun hardnessKnob() = brushes.firstOrNull { it.id == canvas.preset?.id }?.let { b ->
            cc.joycreator.joybrush.core.chrome.BrushKnobs.forBrush(b).firstOrNull { it.key == "stamp.hardness" }?.let { b to it } }
        override fun hardness() = hardnessKnob()?.let { (b, k) -> k.get(BrushTuning.apply(b, tuning)) }
        override fun hardnessTo(v: Float, done: Boolean) {
            val (b, k) = hardnessKnob() ?: return
            tuning = tuning + (b.id to ((tuning[b.id] ?: emptyMap()) + (k.key to v)))
            applyTool()
            if (done) prefs.edit().putString(PREF_TUNING, BrushTuning.encode(tuning)).apply()
        }
        private var opacityBefore: LayerStack? = null
        override fun layerOpacity(): Float? = canvas.layers.active.takeIf { !it.locked }?.opacity
        override fun layerOpacityTo(v: Float, done: Boolean) {
            val before = opacityBefore ?: canvas.layers.also { opacityBefore = it }
            val id = before.active.id
            if (done) { canvas.commitLayerOpacity(before, id, v); opacityBefore = null } else canvas.previewLayerOpacity(id, v)
        }
        override fun hint(words: String?) = if (words == null) hud.hide() else hud.showHint(words)
    }

    private fun tapFor(s: cc.joycreator.joybrush.core.input.FingerSettings, job: cc.joycreator.joybrush.core.input.FingerJob): String {
        if (s.everyFingerPaints) return ""
        val n = (2..4).firstOrNull { s.job(cc.joycreator.joybrush.core.input.FingerMove.of(it, cc.joycreator.joybrush.core.input.FingerMove.Kind.TAP)!!) == job } ?: return ""
        return " (or tap with ${listOf("two", "three", "four")[n - 2]} fingers)"
    }

    /** JB-FINGERS "Last tool": what was used before the brush or tool in the hand. */
    private val lastTool = cc.joycreator.joybrush.core.chrome.LastTool()
    private fun handNow(): cc.joycreator.joybrush.core.chrome.LastTool.Hand = when {
        selectInHand -> cc.joycreator.joybrush.core.chrome.LastTool.Hand(cc.joycreator.joybrush.core.chrome.LastTool.Kind.SELECT)
        fillInHand -> cc.joycreator.joybrush.core.chrome.LastTool.Hand(cc.joycreator.joybrush.core.chrome.LastTool.Kind.FILL)
        cloneInHand -> cc.joycreator.joybrush.core.chrome.LastTool.Hand(cc.joycreator.joybrush.core.chrome.LastTool.Kind.CLONE)
        else -> cc.joycreator.joybrush.core.chrome.LastTool.Hand(cc.joycreator.joybrush.core.chrome.LastTool.Kind.BRUSH, tools.active, tools.current)
    }

    private fun takeLastTool() {
        val h = lastTool.back(handNow())
        if (h == null || !canTakeUp(h)) {
            toast("Use another brush or tool first, then this goes back to it."); return
        }
        popovers.close()
        val name = takeUp(h)
        lastTool.used(handNow())
        toast(name)
    }

    private fun canTakeUp(h: cc.joycreator.joybrush.core.chrome.LastTool.Hand) = h.kind != cc.joycreator.joybrush.core.chrome.LastTool.Kind.BRUSH ||
        h.slot != null && brushes.any { it.id == h.state?.brushId }

    /** Puts [h] in the hand, if [canTakeUp]; its name. */
    private fun takeUp(h: cc.joycreator.joybrush.core.chrome.LastTool.Hand): String =
        when (h.kind) {
            cc.joycreator.joybrush.core.chrome.LastTool.Kind.SELECT -> { takeSelectInHand(); placing.forget(); "Select" }
            cc.joycreator.joybrush.core.chrome.LastTool.Kind.FILL -> { takeFill(); "Paint bucket" }
            cc.joycreator.joybrush.core.chrome.LastTool.Kind.CLONE -> { takeClone(); loadCloneSettings(); "Clone" }
            cc.joycreator.joybrush.core.chrome.LastTool.Kind.BRUSH -> {
                if (selectInHand) leaveSelect()
                leaveFill()
                val slot = h.slot!!
                val kept = tools.slots[slot]?.takeIf { it.brushId == h.state!!.brushId } ?: h.state!!
                tools = ToolMemory(slot, tools.slots + (slot to kept))
                applyTool()
                brushes.first { it.id == h.state!!.brushId }.name
            }
        }

    /** What was in the hand when a finger came down: a palm that lay on a tool's button took that tool up. */
    private var handBeforeFinger: cc.joycreator.joybrush.core.chrome.LastTool.Hand? = null

    /** Kids mode's way out: a two-second hold, which a small hand does not do by accident. */
    private var kidsPill: View? = null

    /** [v] does [act] only when held for two seconds; a tap says so. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun holdToLeave(v: View, act: () -> Unit) {
        val go = Runnable { v.isPressed = false; v.alpha = 1f; act() }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.animate().alpha(0.4f).setDuration(KIDS_HOLD_MS).start()
                    v.postDelayed(go, KIDS_HOLD_MS)
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    v.removeCallbacks(go)
                    v.animate().cancel(); v.alpha = 1f
                    if (e.actionMasked == android.view.MotionEvent.ACTION_UP && e.eventTime - e.downTime < KIDS_HOLD_MS)
                        toast(KIDS_HINT)
                }
            }
            true
        }
        // A screen reader or a keyboard has no two-second hold: its click is deliberate.
        v.setOnClickListener { act() }
    }

    /** JBF-a: "Draw, or start from a photo", on a page with nothing on it. */
    private var startLine: cc.joycreator.joybrush.android.picture.StartLine? = null
    private var penNear = false

    /**
     * Not in Kids (a small hand's tap would leave the drawing for the phone's files), not with the buttons hidden, not under
     * an open panel, and not when the drawing was opened for something (Studio's picture, a board, a bench).
     */
    private fun startLineAllowed() {
        startLine?.allow(!loadingDrawing && !benchMode && chromeShown && !popovers.isOpen && !fingerModes.inKids &&
            !guideOverlay.adjusting && (reference.bitmap == null || reference.visibility != View.VISIBLE) &&
            intent?.extras?.keySet().orEmpty().all { it == cc.joycreator.joybrush.android.library.DrawingLibrary.EXTRA_DRAWING })
    }

    private fun askStartLine() {
        val line = startLine ?: return
        val asked = line.question()
        canvas.askBlankPage { blank -> if (!destroyed) line.pageIs(blank, asked) }
    }

    private fun setUpFingers() {
        val pill = drawerText("Kids: hold to leave", 12f).apply {
            setPadding(dp(14), dp(7), dp(14), dp(7))
            setTextColor(kit.p.drawerInk)
            background = GradientDrawable().apply { setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(kit.p.ground, 153)); cornerRadius = dp(16).toFloat() }
            kit.label(this, "Every finger paints. Hold for two seconds to go back to Draw")
            visibility = View.GONE
        }
        holdToLeave(pill) { fingerModes.switchTo(cc.joycreator.joybrush.core.input.FingerModes.DRAW) }
        overlaysView.addView(pill, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = kit.dpi(28f) })
        kidsPill = pill
        canvas.fingerToolInHand = { selectInHand || fillInHand || cloneInHand || lineEraserInHand() }
        canvas.toolTakesHold = { cloneInHand }
        canvas.fingerKeepsPage = { x, y -> !chromeShown || docBoardsRef?.let { it.scrollsAt(x, y) || it.linkAt(x, y) != null } == true }
        canvas.onFingerJob = { fingerModes.run(it) }
        canvas.onFingerDragJob = { job, phase, travel -> fingerModes.drag(job, phase, travel) }
        canvas.onPageLocked = { fingerModes.lockedPage(it) }
        selection?.onFingerSelects = { on -> fingerModes.change {
            it.with(cc.joycreator.joybrush.core.input.FingerMove.ONE_DRAG, if (on) cc.joycreator.joybrush.core.input.FingerJob.SELECT else cc.joycreator.joybrush.core.input.FingerJob.MOVE_PAGE) } }
        selection?.onFingerFoundNothing = { fingerModes.fingerFoundNothing() }
        fingerModes.start()
    }

    /** The modes, in Joybot's chat: tap one to be in it. Kids is left by a two-second hold. */
    private fun addFingerModeRows(box: LinearLayout, leave: (() -> Unit) -> Unit) {
        val now = fingerModes.modes
        for (m in now.modes) {
            val on = m.id == now.currentId
            val row = menuRow(m.name + if (on) "  ✓" else "", cc.joycreator.joybrush.android.fingers.FingerSentences.about(m)) {
                if (on && fingerModes.inKids) toast(KIDS_HINT) else leave { fingerModes.switchTo(m.id) }
            }
            if (fingerModes.inKids && !on) holdToLeave(row) { leave { fingerModes.switchTo(m.id) } }
            box.addView(row)
            if (on) box.addView(drawerText(cc.joycreator.joybrush.android.fingers.FingerSentences.about(m), 11f).apply { setTextColor(kit.p.drawerDim) },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(10), 0, dp(10), dp(6)) })
        }
    }
    private val penTrickAdapter by lazy {
        cc.joycreator.joybrush.androidkit.input.PenTrickAdapter({ penTricksNow() }, { runPenTrick(it) })
    }

    private fun runPenTrick(trick: cc.joycreator.joybrush.core.input.PenTrick) {
        when (trick) {
            cc.joycreator.joybrush.core.input.PenTrick.KNIFE_FLIP -> {
                val id = canvas.preset?.id ?: return
                val shipped = brushes.firstOrNull { it.id == id }
                val pos = shipped?.let { cc.joycreator.joybrush.core.chrome.KnifeFlip.nextPosition(BrushTuning.apply(it, tuning)) }
                if (shipped == null || pos == null) { toast("This brush is not a knife, so the pen button has nothing to flip."); return }
                tuning = tuning + (id to ((tuning[id] ?: emptyMap()) + (cc.joycreator.joybrush.core.chrome.KnifeFlip.KEY to pos)))
                applyTool()
                prefs.edit().putString(PREF_TUNING, BrushTuning.encode(tuning)).apply()
                cc.joycreator.joybrush.core.chrome.KnifeFlip.say(BrushTuning.apply(shipped, tuning))?.let { toast(it) }
            }
            cc.joycreator.joybrush.core.input.PenTrick.NEXT_COLOUR -> {
                // There is no stored pair of colours: the two most recent ones act as the pair, so each press swaps between them.
                val recent = ColorRecents.get(this)
                if (recent.size < 2) { toast("Draw with two colours first, then this can swap between them."); return }
                val c = recent[1]
                canvas.colorArgb = c
                canvas.onColorPicked?.invoke(c)
            }
            cc.joycreator.joybrush.core.input.PenTrick.UNDO -> canvas.undo()
            cc.joycreator.joybrush.core.input.PenTrick.PLAY_PAUSE -> boardController?.togglePlaySelected()
            cc.joycreator.joybrush.core.input.PenTrick.ONION -> boardController?.toggleOnionSelected()
            cc.joycreator.joybrush.core.input.PenTrick.LAST_TOOL -> takeLastTool()
            // Select and Nudge are what a stroke does while the button is down (SelectTool), not a press.
            cc.joycreator.joybrush.core.input.PenTrick.SELECT, cc.joycreator.joybrush.core.input.PenTrick.NUDGE,
            cc.joycreator.joybrush.core.input.PenTrick.NONE -> Unit
        }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean =
        lapse?.isOpen != true && penTrickAdapter.onKey(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean =
        penTrickAdapter.onKey(event) || super.onKeyUp(keyCode, event)

    /**
     * The drawer's pictures. A brush from the person's folder that has tip pictures hands them to the preview with its
     * request (the engines need them to draw it); without them the request threw and closed the app (tablet, 11-13).
     */
    private fun drawerPreviewSource(): PreviewSource<android.graphics.Bitmap> {
        val base = unibrush?.drawerPreviews ?: brushPreviews
        return PreviewSource { p, w, h, style, onReady ->
            val images = brushImports.imagesFor(p)
            if (images == null) base.request(p, w, h, style, onReady)
            else brushPreviews.request(cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest.snapshot(
                p, w, h, style, pngs = images), onReady)
        }
    }

    /** The drawer's list: the catalogue (shipped and Unibrush), then the person's own from their folder. */
    private fun rebuildBrushList() {
        val catalog = catalogBrushes ?: shippedBrushes
        val ids = catalog.mapTo(HashSet()) { it.id }
        brushes = catalog + brushImports.brushes.filter { it.id !in ids }
    }

    /** Once, when the folder's brushes first arrive: the saved tools again, now that their brushes exist. */
    private fun restoreImportedTool() {
        val saved = toolsAtStart ?: return
        if (!brushImports.loaded) return
        toolsAtStart = null
        if (!restoreCatalogTools || !saved.contains(cc.joycreator.joybrush.android.library.SuppliesBrushes.ID_PREFIX)) return
        tools = ToolMemory.decode(saved, brushes)
    }

    // JB-0.06: the hidden pen probe. GONE until the owner holds the ⋯ button.
    private lateinit var diag: PenDiagnosticsView
    private lateinit var diagBox: LinearLayout
    private var diagShown = false

    // JB-0.08b / JB-2.15. `ui` is the main thread's queue; `changes` counts the edits that are not in
    // the working file yet, and zero means it is all there.
    private val ui = Handler(Looper.getMainLooper())
    private var changes = 0
    private val strokeSaveClock = StrokeSaveClock(android.os.SystemClock.elapsedRealtime(), AUTOSAVE_WHILE_PAINTING_MS)

    /** Where a save goes. Working is the autosave; Copy is a person's "Save a copy…". */
    private sealed class SaveDest {
        object Working : SaveDest()
        class Copy(val uri: Uri) : SaveDest()
        class Open(val selection: StagedDrawing) : SaveDest()
        class Png(val uri: Uri, val target: PngTarget) : SaveDest() {
            var warnings: List<String> = emptyList()
            /** STU-w-paintframe: nothing was painted over the Studio frame, so nothing was written. */
            @Volatile var nothing = false
        }
        class BoardExport(val uri: Uri, val target: cc.joycreator.joybrush.androidkit.io.BoardExportRequest,
            var warnings: List<String> = emptyList()) : SaveDest()
        class BoardHandoff(val target: cc.joycreator.joybrush.androidkit.io.BoardExportRequest) : SaveDest() {
            var bundle: File? = null
            /** What to tell the person about the sheet that was handed over (a slide shown as its frame). */
            var warnings: List<String> = emptyList()
            /** A plain image board: handed over as its picture alone, not as a sheet with its json. */
            val image: Boolean get() = target.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS
        }
    }

    /** An export on its way to the file picker: [boardId] null = the whole drawing; [layered] = OpenRaster, not PNG. */
    private data class PngTarget(val documentId: String, val boardId: String?, val frameId: String?, val includePaper: Boolean,
                                 val layered: Boolean = false,
                                 /** FX-1: the picture is written into this screen's cache and handed to Studio, not to a file the person chose. */
                                 val toStudio: Boolean = false,
                                 /** With [toStudio]: the picture is see-through, and a second one on its paper goes beside it. */
                                 val paperTwin: Boolean = false,
                                 /** With [toStudio]: the Studio frame under the paint, which stays behind (PaintAlone). */
                                 val frame: cc.joycreator.joybrush.androidkit.io.PaintAlone.Frame? = null,
                                 /** AVA-k: written into the cache like [toStudio], then handed to the room that asked (PartReturn). */
                                 val toPart: Boolean = false,
                                 /** JBF-1: written into the cache, then handed to Android's share sheet. */
                                 val toShare: Boolean = false,
                                 /** JBX-19: the editable lines written as an SVG, not pixels. */
                                 val svg: Boolean = false,
                                 /** JBX-19: with [layered], the layers go out as a Photoshop file instead of OpenRaster. */
                                 val psd: Boolean = false,
                                 /** JBX-20: a flat picture as JPEG or WebP (flattened onto white where clear), not PNG. */
                                 val format: cc.joycreator.joybrush.androidkit.io.PictureFormat = cc.joycreator.joybrush.androidkit.io.PictureFormat.PNG)
    private var pendingPng: PngTarget? = null
    private var pendingBoardExport: cc.joycreator.joybrush.androidkit.io.BoardExportRequest? = null
    private var boardBackdrop: cc.joycreator.joybrush.android.board.BoardBackdrop? = null
    private val boardExports by lazy { cc.joycreator.joybrush.android.board.BoardExportCoordinator(this,
        { target, name, mime ->
            if(target.format in listOf(cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.STUDIO,
                cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.SPRITE_LAB)) {
                toast("Preparing board…"); requestExport(SaveDest.BoardHandoff(target))
                return@BoardExportCoordinator
            }
            pendingBoardExport = target
            val intent = Intent(if(target.folder) Intent.ACTION_OPEN_DOCUMENT_TREE else Intent.ACTION_CREATE_DOCUMENT).apply {
                if(!target.folder) { addCategory(Intent.CATEGORY_OPENABLE); type = mime; putExtra(Intent.EXTRA_TITLE,name) }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            launch(intent, REQUEST_BOARD_EXPORT)
        }, { why -> toast(why) },
        frost={ drawing,target -> boardBackdrop?.draw(drawing,target) },
        refreshBackdrop={ changed -> boardBackdrop?.refresh(changed) },
        covering={ parts ->
            exportSheet = parts
            underExportSheet.covered(parts)
            (boardOverlay as? cc.joycreator.joybrush.android.board.BoardUnderChrome)?.look()
        }) }
    /** BRD-sheet: the open export sheet's parts; the tools and the board's own bars are not drawn under them. */
    private var exportSheet: List<View> = emptyList()
    private val underExportSheet = cc.joycreator.joybrush.android.board.UnderSheet { listOf(strip, column) }

    private var loadingDrawing = true
    private var replacingDrawing = false
    private var workingSaveAllowed = false
    /**
     * The drawing on disk is NOT on the canvas: it would not open, or the save before it did not finish. The canvas is
     * blank and autosave is off (so the file is left alone), which means nothing drawn now could ever be saved. So
     * nothing may be drawn, and the person is asked what to do ([showDrawingDidNotOpen]). Work-loss audit 2026-11-10:
     * this state used to be a blank canvas that took strokes, one toast, and then every autosave failing in silence;
     * and "Open…" from it loaded another drawing whose autosave then replaced the one that had not opened.
     */
    private var drawingUnopened = false
    private var unopenedDialog: cc.joycreator.joybrush.android.chrome.JbShown? = null
    /** The debug stroke replay owns this screen: it never saves the working file, and says nothing about not saving. */
    private var benchMode = false
    /**
     * Debug only (`jb_bench_life`): the stroke replay runs as a REAL drawing on this file of its own (the cache folder,
     * never the Library), so the saves, the pause, a rebuilt screen and lost graphics all take the paths a person's
     * drawing takes, and what comes back can be compared with what was painted (bench/LifeDigest; JBX-37).
     */
    private var benchLifeFile: File? = null
    private var benchLifeSpec: cc.joycreator.joybrush.android.bench.BenchRunner.Spec? = null
    private var benchLifeReported = false
    private var destroyed = false
    private var recoveringDrawing = false
    private var drawingLoadVersion = 0
    private var recoveryVersion = 0
    private var recoveryTimeout: Runnable? = null
    /** The Open path's watchdog while its drawing is going onto the canvas ([JbCanvasView.onLoadProgress] pushes it back). */
    private var loadWatch: Runnable? = null
    private val recovery by lazy {
        DrawingRecovery(File(cacheDir, "joybrush-recovery-${UUID.randomUUID()}.joybrush"))
    }

    /**
     * EVERY save goes through this one queue (JB-2.15): a request is an entry that waits its turn,
     * never a flag that can be cleared or a call that can return without doing its work. The three
     * work-loss bugs of the first wiring were one bug — a copy asked for during an autosave was
     * dropped, an undo could eat a save owed by a stroke, and a copy could be taken with the pen
     * down — and all three are the queue's job now. There is deliberately no `saveOwed` boolean.
     */
    private val saves = SaveQueue(object : SaveTarget<SaveDest> {
        override val strokeInProgress: Boolean get() = !destroyed &&
            (canvas.strokeInProgress || loadingDrawing || recoveringDrawing)
        override fun start(reason: SaveReason, destination: SaveDest, finished: (String?) -> Unit) {
            beginSave(destination) { problem ->
                // Advancing can synchronously start another queued operation. The leaving
                // handoff must cover that operation too, including any later Working save.
                if (destination is SaveDest.Working) pauseSaveHandoff.queueAdvanced(problem, false)
                if (destination !is SaveDest.Working && destination !is SaveDest.Open) exportFinished(destination, problem)
                finished(problem)
                finishPauseSaveIfDrained()
            }
        }
    })

    private var viewPausePending = false
    private val workingSaveNotice = WorkingSaveNotice()
    /** Home or Back was pressed with marks not yet saved: the screen goes when they are. */
    private var leaveWhenSaved = false
    /** Exports and copies asked for and not yet finished; leaving now would drop them without a word. */
    private var exportsOwed = 0
    /** Home or Back was pressed during one: the screen goes once it has said how it ended. */
    private var leaveAfterExport = false
    private val leaveNow = Runnable { if (leavingByHome) goHome() else goBack() }
    /** The last way out asked for was the home button, not Android's Back. */
    private var leavingByHome = false
    /** STU-w-paintframe: painted since it came from Studio, and not sent back yet. */
    private var owedToStudio = false
    /** It is on its way there. */
    private var goingToStudio = false
    /** It could not be sent: the next Back just leaves. */
    private var studioRefused = false
    /** The drawing was just saved into the room kept back for a full phone; the person is told once it lands. */
    @Volatile private var savedFromReserve = false
    private val pauseSaveHandoff = WorkingSaveHandoff(workingSaves)
    private var restoreSaveWait: AutoCloseable? = null

    /** The autosave the last change asked for, and the one the screen leaving asks for. */
    private val idleSave = Runnable { if (changes > 0) saves.request(SaveReason.IDLE, SaveDest.Working) }

    /** JBR-d: the chat is made on Joybot's first open; the screen's life reaches it only after that. */
    private var chatMade = false

    /** JBR-d: any tap ends Joybot's hands-free listening (RoomChat). */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> JoyBrushEvents.touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> JoyBrushEvents.touching = false
        }
        if (chatMade) roomChat?.onTouch(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_SOUND) {
            // Allowed or not, the recording goes ahead; without the microphone it has no sound.
            JbScreenRecorder.start(this, withSound = grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED)
            return
        }
        if (requestCode == REQ_CAMERA) {
            if (grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) takePhoto()
            else toast("Without the camera a photo can still come from your photos.")
            return
        }
        if (chatMade) roomChat?.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    /**
     * EVD-i: a lecture wants the voice, so the microphone is asked for first when it is not allowed yet (Android's box,
     * the person's tap); then Android asks to allow the screen recording and it begins.
     */
    private fun startScreenRecording() {
        val mic = android.Manifest.permission.RECORD_AUDIO
        if (checkSelfPermission(mic) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(mic), REQ_RECORD_SOUND)
        } else {
            JbScreenRecorder.start(this, withSound = true)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (chatMade) roomChat?.onConfigurationChanged(newConfig)
        // JBW-4: the standing brush panels belong to a wide window; turned upright, a phone has no room beside them.
        if (newConfig.screenWidthDp < BRUSH_DOCK_FROM_DP) closeBrushDock()
    }

    /** Pausing the GL thread, once a snapshot has answered or the wait for one is up. */
    private val pauseView = Runnable { pauseViewNow() }

    /** Back closes an open menu first (the smoke test, 2026-10-18: it left the drawing with a layer menu still open). */
    @Deprecated("Back on a plain Activity")
    override fun onBackPressed() {
        if (closeOneOver()) return                                  // the chat, then a menu (Android 12 and older)
        if (workingSaveNotice.unsaved || owesASave() || exportsOwed > 0 || backSends()) { goBack(); return }
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** W1-P032: a Quick sketch made over the lock screen: drawing only, and it ends with the screen. */
    private val lockedSketch: Boolean by lazy { this is cc.joycreator.joybrush.android.quicksketch.LockedJoyBrushActivity || intent?.getBooleanExtra(cc.joycreator.joybrush.android.quicksketch.QuickSketchPolicy.EXTRA_LOCKED, false) == true }

    private fun refuseWhileLocked(): Boolean {
        if (cc.joycreator.joybrush.android.quicksketch.QuickSketchPolicy.mayStartAnotherScreen(lockedSketch)) return false
        toast("Unlock your phone to do that")
        return true
    }

    override fun startActivity(intent: Intent?) { if (!refuseWhileLocked()) super.startActivity(intent) }
    override fun startActivity(intent: Intent?, options: Bundle?) { if (!refuseWhileLocked()) super.startActivity(intent, options) }
    @Deprecated("The picker route this screen uses")
    override fun startActivityForResult(intent: Intent?, requestCode: Int, options: Bundle?) {
        @Suppress("DEPRECATION") if (!refuseWhileLocked()) super.startActivityForResult(intent, requestCode, options)
    }

    /** A bench says who closed its screen: on the Note 9 the first one after an install closed itself, twice (12-23). */
    override fun finish() {
        activeBench?.screen("finish asked by " + Throwable().stackTrace.drop(1).take(4).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName })
        super.finish()
    }

    override fun onStop() {
        super.onStop()
        activeBench?.screen("stopped")
        // The screen turning off (or Back) ends a locked sketch; onPause has already asked for its save.
        if (cc.joycreator.joybrush.android.quicksketch.QuickSketchPolicy.shouldFinishOnStop(lockedSketch, isChangingConfigurations)) finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        touched = savedInstanceState?.getBoolean("touched") == true
        owedToStudio = savedInstanceState?.getBoolean("owed_to_studio") == true
        stagedToSave = savedInstanceState?.getString("staged_to_save")
        cameraShot = savedInstanceState?.getString("camera_shot")?.let(::File)
        keptView = savedInstanceState?.getFloatArray("view"); keptViewOf = savedInstanceState?.getString("view_of")
        pendingBoardExport = cc.joycreator.joybrush.android.board.BoardExportCoordinator.restore(savedInstanceState?.getBundle("board_export"))
        savedInstanceState?.getString("png_document")?.let { document ->
            val board = savedInstanceState.getString("png_board")
            if (board != null || savedInstanceState.getBoolean("png_whole")) pendingPng = PngTarget(document, board,
                savedInstanceState.getString("png_frame"), savedInstanceState.getBoolean("png_paper"), savedInstanceState.getBoolean("png_layered"),
                svg = savedInstanceState.getBoolean("png_svg"),
                psd = savedInstanceState.getBoolean("png_psd"),
                format = cc.joycreator.joybrush.androidkit.io.PictureFormat.fromName(savedInstanceState.getString("png_format")))
        }
        if (lockedSketch) {
            // W1-P032: over the lock screen, which stays locked (no keyguard dismissal is ever requested). The screen
            // is left to time out so the sketch ends and saves by itself.
            if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
            else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        } else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        canvas = JbCanvasView(this)
        getSharedPreferences(CHROME_PREFS, MODE_PRIVATE).getString(PREF_NEW_PAPER,null)?.let { saved ->
            try { canvas.applyDocumentPaper(Json.decodeFromString(Paper.serializer(), saved)) }
            catch (_: Exception) { /* An obsolete preference must not prevent opening the app. */ }
        }
        // Debug-only lifecycle probe: tests use the real EGL destruction/resume path.
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            intent.getBooleanExtra("joybrush_test_recreate_context", false)) {
            canvas.preserveEGLContextOnPause = false
        }
        kit = ChromeKit(this)
        prefs = getSharedPreferences(CHROME_PREFS, Context.MODE_PRIVATE)
        if (!benchMode) fileIo.execute {   // an export the app was closed in the middle of
            val cut = exportNote.leftOver()
            if (cut.isNotEmpty()) ui.post { val say = { toast(cut.joinToString(" ")) }; if (inFront) say() else whenInFront += say }
        }
        prefs.getString(PREF_STAGED, null)?.let { left ->
            prefs.edit().remove(PREF_STAGED).apply()
            if (stagedToSave == null && File(left).isFile) { stagedToSave = left; whenInFront += { askWhereForStaged("it could not be reached") } }
        }
        canvas.mediaWaterAB = WaterTest.of(prefs.getString(PREF_WATER_TEST, null)).ab
        canvas.setMediaAtlas(prefs.getString(PREF_PAINT_ENGINE, DEFAULT_PAINT_ENGINE) == "atlas")
        canvas.setMediaFastWater(prefs.getBoolean(PREF_FAST_WATER, false))
        canvas.setMediaFastPaint(prefs.getBoolean(PREF_FAST_PAINT, false))
        canvas.setMediaQuickTilt(prefs.getBoolean(PREF_QUICK_TILT, false))
        canvas.setMediaCoarseRun(prefs.getBoolean(PREF_COARSE_RUN, false))
        cc.joycreator.joybrush.androidkit.gl.media.WetSheet.flowSpeed = prefs.getFloat(PREF_WATER_SPEED, 1f).toDouble()
        canvas.setWetSheet(prefs.getBoolean(PREF_WET_SHEET, DEFAULT_WET_SHEET))
        applyWashTaste()
        // Each tool as the person left it; the first shipped brush of each kind on a first visit (JB-1.05b, JB-2.01).
        pendingCatalogTools = prefs.getString(PREF_TOOLS, null)
        toolsAtStart = pendingCatalogTools
        catalogToolsPending = UnibrushActivation.SHIPPING_ENABLED || pendingCatalogTools?.contains("unibrush.") == true
        tools = ToolMemory.decode(pendingCatalogTools, brushes)
        tuning = BrushTuning.decode(prefs.getString(PREF_TUNING, null))
        prefs.getString(PREF_TUFT, null)?.let { old ->
            // The first format: carry the owner's Sable tuning over rather than lose it.
            tuning = BrushTuning.fromLegacyTuft(old, brushes) + tuning
            prefs.edit().putString(PREF_TUNING, BrushTuning.encode(tuning)).remove(PREF_TUFT).apply()
        }
        placement = StripPlacement.decode(prefs.getString(PREF_STRIP, null))
        canvas.editableLines = BrushLinePreferences(prefs).enabled(canvas.preset)
        val overlays = buildOverlays()
        overlaysView = overlays
        // The brush's outline under a hovering pen (2026-11-11): under every other overlay, and it takes no touch.
        val hoverOutline = cc.joycreator.joybrush.android.chrome.HoverOutlineView(this)
        overlays.addView(hoverOutline, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val hoverAt = IntArray(2); val canvasAt = IntArray(2)
        canvas.onPenHover = { x, y, tilt, orientation, hovering ->
            penNear = hovering
            if (!hovering || canvas.strokeInProgress) hoverOutline.hide() else {
                hoverOutline.getLocationOnScreen(hoverAt); canvas.getLocationOnScreen(canvasAt)
                hoverOutline.show(x + canvasAt[0] - hoverAt[0], y + canvasAt[1] - hoverAt[1], tilt, orientation, canvas.view.zoom, canvas.preset)
            }
        }

        // JBF-a: under every other overlay, so whatever is open lies over it.
        val line = cc.joycreator.joybrush.android.picture.StartLine(this, kit.p.drawerInk, kit.p.ground) { askForPictures() }
        overlays.addView(line, 1, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        startLine = line
        val glass = cc.joycreator.joybrush.androidkit.input.RestingHand(resources.displayMetrics.xdpi / 25.4f, page = false)
        canvas.hand.beside = glass
        val root = object : FrameLayout(this) {
            private val overlaysAt = IntArray(2)
            private val rootAt = IntArray(2)
            private val startTouch = cc.joycreator.joybrush.android.picture.StartTouch(context, { e ->
                overlays.getLocationInWindow(overlaysAt); getLocationInWindow(rootAt)
                // The pen's button, and a palm by a hovering pen, have their own meanings.
                (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) == 0 && !(penNear && e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER).also { if (it && e.actionMasked == MotionEvent.ACTION_DOWN) android.util.Log.i("JoyBrushPage", "a finger while the pen is near: the page's") } &&
                    line.takesTouchAt(e.x + rootAt[0] - overlaysAt[0], e.y + rootAt[1] - overlaysAt[1])
            }, { e -> super.dispatchTouchEvent(e) }, { android.util.Log.i("JoyBrushPage", "photos asked for from the empty page"); askForPictures() })
            // No stroke or layer edit can race startup restore or preservation-before-Open.
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                restingFingers.seen(event) // G15: every pointer, before any child splits the stream
                if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    val i = event.actionIndex
                    val held = if (event.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER) glass.fingerSince() else null
                    if (event.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER && glass.fingerSince() == null) handBeforeFinger = handNow()
                    if (held != null) {
                        getLocationInWindow(rootAt)
                        // What a palm on a button opened goes, and the tool it took up is put down again: the pen writes on.
                        if (popovers.penLands(event.getX(i) + rootAt[0], event.getY(i) + rootAt[1], held))
                            handBeforeFinger?.takeIf { !it.same(handNow()) && canTakeUp(it) }?.let { takeUp(it) }
                    }
                }
                return if (loadingDrawing || replacingDrawing || recoveringDrawing || canvas.needsRecovery || drawingUnopened) true
                    // The hand holding the pen presses no button, and is no tap on the empty page's words.
                    else glass.filter(event) { startTouch.seen(it) || super.dispatchTouchEvent(it) }
            }
        }
        root.addView(canvas, FrameLayout.LayoutParams(MATCH, MATCH))
        cc.joycreator.joybrush.android.picture.PictureDrop.listen(this, root) { uris, x, y ->
            when {
                refuseWhileLocked() -> Unit
                uris.isEmpty() -> toast("Only pictures can be dropped onto a drawing.")
                else -> importPictures(uris, at = x to y)
            }
        }
        boardBackdrop=cc.joycreator.joybrush.android.board.BoardBackdrop(this,canvas)
        val fillPreview=cc.joycreator.joybrush.android.board.FillPenPreview(this,canvas.view)
        root.addView(fillPreview,FrameLayout.LayoutParams(MATCH,MATCH))
        canvas.onFillPreview={ fillPreview.state=it }
        // The eyedropper's ring is drawn over the canvas and is exactly its size, so the canvas's own coordinates are the ring's.
        root.addView(ring, FrameLayout.LayoutParams(MATCH, MATCH))
        // The pinned reference floats over the drawing, full-bleed like it, under the chrome. It is a view, never a layer.
        val overPage = cc.joycreator.joybrush.android.chrome.OverPageLayout(this, canvas.hand)
        root.addView(overPage, FrameLayout.LayoutParams(MATCH, MATCH))
        reference = ReferenceView(kit)
        overPage.addView(reference, FrameLayout.LayoutParams(MATCH, MATCH))
        // JB-2.12: the guides, over the drawing and the reference, under the chrome. A view, never a layer.
        guideOverlay = GuideOverlayView(kit, canvas.view).apply {
            // JBX-04: a finished drag (finger up or cancelled) reaches guidesChanged() once, which makes it ONE Undo step.
            onChanged = { next, done -> guides = next; placeSymmetryWidget(); if (done) guidesChanged() }
        }
        overPage.addView(guideOverlay, FrameLayout.LayoutParams(MATCH, MATCH))
        // The media brushes' safe zone: the canvas knows the brush's reach and the pin's own window,
        // so it hands the radius over; the overlay draws the circle and the darkening outside it.
        val showSafeZone = {
            guideOverlay.mediaBrushInHand = canvas.mediaBrushInHand
            guideOverlay.safeZoneRadiusDocPx = canvas.safeZoneRadiusDocPx
        }
        canvas.onSafeZoneChanged = showSafeZone
        showSafeZone()
        // The symmetry widget floats beside the line: over the drawing and the guide, under the chrome.
        symmetryWidget = SymmetryWidgetView(kit).apply {
            onChanged = { next, done ->
                guides = next
                // The copies follow the count while it is being scrubbed; the guide is remembered when the finger lifts.
                guideOverlay.settings = next
                canvas.symmetryGuide = next.symmetry
                if (done) guidesChanged()
            }
        }
        overPage.addView(symmetryWidget, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START))
        symmetryWidget.topClearance = { if (::topBar.isInitialized && topBar.visibility == View.VISIBLE && topBar.alpha > 0f) topBar.bottom else 0 }
        boardOverlay = cc.joycreator.joybrush.android.board.BoardUnderChrome(this) { listOf(strip, column) + exportSheet }
            .apply { onMoved = { post { boardController?.refreshTransform() } } }
        overPage.addView(boardOverlay, FrameLayout.LayoutParams(MATCH, MATCH))
        boardController = BoardRuntimeController(this, boardOverlay, object : BoardRuntimeController.Host {
            override fun passToPage(event: android.view.MotionEvent): Boolean {
                val from = IntArray(2).also { boardOverlay.getLocationOnScreen(it) }
                val to = IntArray(2).also { canvas.getLocationOnScreen(it) }
                val at = android.view.MotionEvent.obtain(event)
                at.offsetLocation((from[0] - to[0]).toFloat(), (from[1] - to[1]).toFloat())
                return canvas.dispatchTouchEvent(at).also { at.recycle() }
            }
            override fun ensureDocument(ready: (cc.joycreator.joybrush.core.doc.JbDocument) -> Unit) = canvas.ensureBoardDocument(ready)
            override fun edit(change: (cc.joycreator.joybrush.core.doc.JbDocument) -> cc.joycreator.joybrush.core.doc.RegionChange) = canvas.editBoards(change)
            override fun selectFrame(boardId: String, frameId: String) = canvas.selectBoardFrame(boardId, frameId)
            override fun boardView(change: (cc.joycreator.joybrush.core.doc.JbDocument) -> cc.joycreator.joybrush.core.doc.JbDocument) = canvas.viewBoards(change)
            override fun previewClipMove(boardId: String?, rect: cc.joycreator.joybrush.core.doc.RectPx?) = canvas.previewClipMove(boardId,rect)
            override fun preview(frames: Map<String, String>) = canvas.previewBoardFrames(frames)
            override fun previewTweens(frames: Map<String, String>, tweens: Map<String, cc.joycreator.joybrush.core.anim.TweenFrameSample>) =
                canvas.previewBoardFrames(frames, tweens)
            override fun tile(boardId: String?,ready: (String?) -> Unit) = canvas.setTileBoard(boardId,ready)
            override fun onion(boardId: String?) = canvas.setOnionBoard(boardId)
            override fun tilePreviewRect(boardId: String, rect: cc.joycreator.joybrush.core.doc.RectPx?) = canvas.setTilePreviewRect(boardId, rect)
            override fun transform() = canvas.view
            override fun contentRevision() = canvas.boardContentRevision
            override fun sampleScreen(points: FloatArray,ready: (IntArray) -> Unit) = canvas.sampleScreen(points,ready)
            override fun refreshBackdrop(changed: () -> Unit) { boardBackdrop?.refresh(changed) }
            override fun frost(canvas: android.graphics.Canvas,view: View) { boardBackdrop?.draw(canvas,view) }
            override fun refusal(message: String) {
                cc.joycreator.joybrush.android.chrome.JbPopups.note(this@JoyBrushActivity, message, long = false)
            }
            override fun export(boardId: String) { pngOptions(layersBtn, boardId) }
            override fun documentLinks(boardId: String) = docBoardsRef?.links(boardId).orEmpty()
            override fun followLink(board: cc.joycreator.joybrush.core.doc.Board, link: String) { docBoardsRef?.follow(board, link) }
            override fun exportScene() { canvas.ensureBoardDocument { boardExports.showScene(it) } }
            override fun selectionChanged(bounds: cc.joycreator.joybrush.core.doc.RectPx?) { updateLayerPreviewAspect(bounds); updateAnimationLayerMarkers(); boardThumbnailRevision++; refreshThumbs() }
            override fun thumbnails(boardId: String, frames: List<String>, width: Int, height: Int, ready: (Map<String, IntArray>) -> Unit) =
                canvas.boardFrameThumbnails(boardId, frames, width, height, ready)
            override fun spriteThumbnails(boardId: String, cells: List<Int>, width: Int, height: Int, ready: (Map<Int, IntArray>) -> Unit) =
                canvas.boardSpriteThumbnails(boardId, cells, width, height, ready)
        })
        // DOC-1h: document boards' pages on the paper, and a finger scrolling them (web-page chaining, owner D1).
        val docBoards = cc.joycreator.joybrush.android.board.DocBoardRuntime(object : cc.joycreator.joybrush.android.board.DocBoardRuntime.Host {
            override val context: android.content.Context get() = this@JoyBrushActivity
            override val view get() = canvas.view
            override fun setUnderlay(id: String, rect: cc.joycreator.joybrush.core.doc.RectPx?, picture: android.graphics.Bitmap?, uploaded: () -> Unit) =
                canvas.setBoardUnderlay(id, rect, picture, uploaded)
            override fun retainUnderlays(keep: Set<String>) = canvas.retainBoardUnderlays(keep)
            override fun saveView(change: (cc.joycreator.joybrush.core.doc.JbDocument) -> cc.joycreator.joybrush.core.doc.JbDocument) = canvas.viewBoards(change)
        })
        canvas.fingerScroll = docBoards.fingerScroll
        // DOC-1i: with the UI hidden, a finger tap plays a clip or toggles a tile (only once a pen has been seen, G1).
        // DOC-1w: on a document's link it follows the link.
        canvas.onFingerTap = { x, y ->
            val link = docBoards.linkAt(x, y)
            if (link != null) docBoards.follow(link.first, link.second) else if (!chromeShown) boardController?.hiddenTap(x, y)
        }
        canvas.onFingerHold({ x, y -> if (!chromeShown) boardController?.hiddenPress(x, y) }, { boardController?.hiddenRelease() })
        canvas.onBoardsChanged = { boardController?.documentChanged(it); docBoards.documentChanged(it); updateAnimationLayerMarkers(); askStartLine() }
        docBoardsRef = docBoards
        canvas.onTileBoardChanged = { boardController?.tileChanged(it) }
        // A pen stroke over a line selection ends it, as in Concepts (D12).
        canvas.onBeforeStroke = { boardController?.stopPreview(); endLineSelection(); drewThisVisit = true; startLine?.strokeBegins() }
        // The Select tool and its box, row and bar go in before the chrome so the chrome's panels open over them.
        setUpSelect(root)
        root.addView(overlays, FrameLayout.LayoutParams(MATCH, MATCH))
        setUpFingers()
        // Joy Brush's identity, as a hairline along the very top (visual language §4.2): the section colour, never a button.
        hairline = View(this).apply { background = JbColors.roomGradient(this@JoyBrushActivity) }
        root.addView(hairline, FrameLayout.LayoutParams(MATCH, kit.dpi(2f), Gravity.TOP))
        setContentView(root)
        initializeUnibrush()
        applyTool()
        brushImports.load()
        // P036: papers from the person's folder and Joy packs join the Paper sheet after the shipped ones.
        cc.joycreator.joybrush.android.library.SuppliesPapers.install(this, { canvas.documentPaper }) { p -> canvas.applyDocumentPaper(p) }
        restoreReference()
        // Four fingers tap: the chrome goes, the picture stays (JB-2.02's gesture, JB-2.01's one toggle).
        canvas.onToggleUi = { toggleChrome() }
        // JB-2.04: the column follows the stack, and anything refused is said in words.
        canvas.onLayersChanged = { stack -> layersChanged(stack) }
        canvas.onRefused = { why -> toast(why) }
        canvas.onCombineClipsRequired = { a,b -> boardController?.offerCombine(a,b) }
        canvas.onNotice = { sentence -> toast(sentence) }
        canvas.onNoticeUndo = { sentence, undo ->
            cc.joycreator.joybrush.android.chrome.JbPopups.note(this, sentence, action = "Undo", onAction = Runnable { undo() })
        }
        canvas.onMergeWouldChange = { why, flatten, anyway ->
            cc.joycreator.joybrush.android.chrome.JbPopups.ask(this, cc.joycreator.joybrush.android.chrome.JbAsk.Kind.YES_NO)
                .title("This would change your picture").message(why)
                .positive("Keep the layers").negative(if (flatten) "Flatten anyway" else "Merge anyway") { anyway() }.show()
        }
        // ATLAS-SOLID item 2: a drawing goes onto the canvas a graphics task at a time, and each finished task says the load
        // is still moving. A watchdog waiting on this load then times thirty seconds without progress, not the whole load,
        // so a large drawing is never called stuck while a stuck one still is.
        canvas.onLoadProgress = {
            for (r in listOfNotNull(recoveryTimeout, loadWatch)) { ui.removeCallbacks(r); ui.postDelayed(r, 30_000L) }
        }
        canvas.onGraphicsLost = { documentId -> boardController?.stop(); recoverGraphics(documentId) }
        JoybotHands.attach(joybotEnv)
        setColumnOpen(prefs.getBoolean(PREF_LAYERS_OPEN, false))
        // The top icons re-read the picture behind them whenever it can have changed under them.
        canvas.onViewMoved = { if (::zoomReadout.isInitialized) zoomReadout.zoomMoved(canvas.view.zoom); checkIcons(); guideOverlay.invalidate(); fillPreview.invalidate(); boardController?.refreshTransform(); paperTilt.viewMoved(); selection?.viewMoved(); placeSymmetryWidget() }
        canvas.onGuideLock = { on -> guideOverlay.locked = on }
        // Debug benches (`jb_bench` + `jb_no_guides`): start with no guides and never write them back, so guides left on by
        // an earlier session (Note 9 queue 124: a x5 symmetry line in its adjusting mode took every pen stroke) cannot touch
        // the run, and the phone keeps its own.
        guidesNotSaved = intent.getStringExtra("jb_bench") != null && intent.getBooleanExtra("jb_no_guides", false)
        guides = GuideSettings.decode(if (guidesNotSaved) null else prefs.getString(PREF_GUIDES, null))
        guidesChanged()
        // JBX-04: moving a guide is an Undo step, in order with the strokes around it.
        guideHistory.clear(); committedGuides = guides
        canvas.undoInterceptor = { guideStep(guideHistory.undo(canvasCanUndo)) }
        canvas.redoInterceptor = { guideStep(guideHistory.redo(canvasCanRedo)) }
        reference.onMoved = { saveReferencePlace(); checkIcons() }
        root.post { checkIcons() }
        // JbCanvasView reports this on the UI thread via post(), after every committed stroke,
        // undo, redo and clear. Undo and Redo start disabled -- there is no history yet.
        // Undo, redo, a frame change and a board edit all change the lines under a selection: it ends first.
        canvas.onBeforeHistoryChange = { popovers.close(); boardController?.stopPreview(); selection?.beforeHistoryChange() }
        canvas.onPaperBackdropChanged = { checkIcons() }
        canvas.onPaperChanged = { p -> refreshPaper(p); checkIcons() }
        refreshPaper(canvas.documentPaper)
        canvas.onTilesLost = { count -> toast("$count squares of this drawing were lost by the graphics chip and are blank now. Everything else is saved.") }
        canvas.onHistoryChanged = { canUndo, canRedo ->
            canvasCanUndo = canUndo; canvasCanRedo = canRedo
            // An undo or a redo we let through reports once; anything else is a new step (a stroke, a clear, a layer edit).
            if (canvasHistoryMoves > 0) canvasHistoryMoves-- else guideHistory.noteCanvasStep()
            updateHistoryButtons(canUndo, canRedo)
            askStartLine()
            checkIcons()
            // Every one of those is work that is not in the working file yet, so each one restarts
            // the 30 s clock (JB-0.08b decision 2).
            noteChange()
        }
        // The one thing that releases a save that was waiting for the pen (JB-2.15). An undo, a redo
        // and a clear are history events, NOT this: they must not be able to pay — or cancel — a
        // debt a stroke owes.
        canvas.onStrokeEnded = {
            if (afterStroke.isNotEmpty()) {
                val held = ArrayList(afterStroke); afterStroke.clear()
                ui.post { if (!destroyed) held.forEach { it() } }   // after the stroke's own undo step
            }
            saves.strokeFinished()
            requestOverdueStrokeSave()
            lapse?.strokeEnded()
            // D.02c Decision 3: a colour joins the history when a stroke is FINISHED with it (not on every live change in the
            // picker). An eraser stroke used no colour. The history is only written when this colour is not already first.
            if (!erasing) {
                val c = canvas.strokeColor
                if (ColorRecents.get(this).firstOrNull()?.let { it and 0xFFFFFF } != (c and 0xFFFFFF)) ColorRecents.push(this, c)
            }
            recentBar.setCurrent(canvas.strokeColor)
            // SEL-c: a paint selection that stayed through the stroke picks its paint up again as it is now. SEL-i: once realistic
            // paint has let go of it (its water still writes the layer until it stops: onMediaClipReleased).
            if (PAINT_CLIP_WIRED) { if (canvas.mediaClipHeld) reliftWhenMediaLetsGo = true else selection?.tool?.reliftPaint() }
        }
        canvas.onMediaClipReleased = {
            if (reliftWhenMediaLetsGo) { reliftWhenMediaLetsGo = false; if (PAINT_CLIP_WIRED) selection?.tool?.reliftPaint() }
        }
        if (!benchMode) lapse = cc.joycreator.joybrush.android.timelapse.TimeLapse(this, kit, canvas, lapseHost)
        canvas.onEyedrop = { state -> ring.setState(state) }
        canvas.onColorPicked = { argb ->
            ColorRecents.push(this, argb)
            if (linesSelected()) recolourSelection(argb)
            refreshColour()
        }
        updateHistoryButtons(false, false)
        // JB-0.06: the diagnostics overlay sees every pen event. It only stores numbers, and only
        // while it is visible, so drawing is untouched.
        canvas.onRawEvent = { ev -> diag.onRawEvent(ev); boardController?.penEvent(ev); penTrickAdapter.onMotion(ev)
            if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) { lastTool.used(handNow()); paintedSinceImport = true } }
        goFullScreen(overlays)

        // Debug: the owner's underpaint options as picture sheets (bench/UnderpaintSheetBench); nothing is read or saved.
        if (cc.joycreator.joybrush.android.bench.UnderpaintSheetBench.wanted(this)) {
            benchMode = true
            finishStartup(false)
            cc.joycreator.joybrush.android.bench.UnderpaintSheetBench(this, brushes) { finish() }.start()
            return
        }
        // Debug stroke replay: a fresh unsaved drawing; the working file is neither read nor ever written (bench/BenchRunner).
        val bench =cc.joycreator.joybrush.android.bench.BenchRunner.spec(intent, applicationInfo)
        if (bench != null) {
            // Codex round 4 A/B switch: every neighbourhood looked up afresh (OIL-STEP).
            cc.joycreator.joybrush.androidkit.gl.media.AtlasBench.memo = !intent.getBooleanExtra("jb_nbr_nomemo", false)
        }
        val life = if (bench != null) intent.getStringExtra("jb_bench_life")?.takeIf { it.matches(Regex("[a-z0-9]{1,16}")) } else null
        if (bench != null && life != null) {
            // Not bench mode: every save is real. A first start begins from no file and paints; a screen Android built
            // again (a saved state came with it) opens the file as any screen would and reports what it holds.
            // jb_bench_life_ext: the drawing where real drawings live (shared storage), not in the cache (JB-SAVE-IO bench).
            // jb_recovery_copy: the recovery copies each save whole again, as before 11-20 (to compare).
            if (intent.getBooleanExtra("jb_recovery_copy", false)) cc.joycreator.joybrush.androidkit.io.DrawingRecovery.holdSaved = false
            val f = File((if (intent.getBooleanExtra("jb_bench_life_ext", false)) getExternalFilesDir("bench")?.takeIf { it.isDirectory || it.mkdirs() } else null) ?: cacheDir,
                "bench-life-$life.joybrush")
            benchLifeFile = f
            if (savedInstanceState == null) {
                benchLifeSpec = bench
                // `jb_bench_life_keep`: the file an earlier run left is OPENED, as a drawing picked from the Library is,
                // and this run's strokes go on top of it (the first save after an open; JBX-36).
                if (!intent.getBooleanExtra("jb_bench_life_keep", false)) { f.delete(); File(f.path + ".bak").delete(); File(f.path + ".tmp").delete() }
            }
        } else if (bench != null) {
            benchMode = true
            finishStartup(false)
            cc.joycreator.joybrush.android.bench.SelectPaintBench.bringIn = ::benchBringIn
            activeBench = cc.joycreator.joybrush.android.bench.BenchRunner(canvas, bench, boardController, wordsScreen = wordsScreen, penScreen = penScreen) { finish() }.also { it.start() }
            return
        }
        // Where the person left off, if they left off anywhere.
        restoreWorkingFile()
        // DOOR-4: a Studio frame to paint on says, once, how it goes back.
        if (savedInstanceState == null && studioReturn != null) ui.postDelayed({
            if (!destroyed) cc.joycreator.joybrush.android.chrome.JbPopups.note(this,
                "Paint on top. The Studio button, top left, takes it back.")
        }, 1200L)
    }

    /** DOOR-4: the Studio project this drawing came from (Studio's "Paint on this frame in JoyBrush"), or null. */
    private val studioReturn: String?
        get() = intent?.getStringExtra(cc.joycreator.joybrush.android.handoff.StudioReturn.EXTRA_PROJECT)?.takeIf { it.isNotEmpty() }
    /** W1-P027: the Studio picture layer this drawing was painted from (Back to Studio replaces it), or null. */
    private val studioItem: String?
        get() = intent?.getStringExtra(cc.joycreator.joybrush.android.handoff.StudioReturn.EXTRA_ITEM)?.takeIf { it.isNotEmpty() }

    private var activeBench: cc.joycreator.joybrush.android.bench.BenchRunner? = null

    override fun onResume() {
        super.onResume()
        activeBench?.screen("in front")
        if (chatMade) roomChat?.onResume()
        docBoardsRef?.front(true)
        loadPalettes()
        // Back in front after a newer screen had this drawing: what this one shows is older than the file. Start again
        // from the file, which claims it for this screen.
        if (workingSaveAllowed && !benchMode && workingPath()?.let { WorkingFileOwners.takenOver(it, this) } == true) {
            android.util.Log.i("JoyBrushSave", "a newer screen saved this drawing: loading it again")
            workingSaveAllowed = false
            workingPath()?.let { WorkingFileOwners.claim(it, this) }
            recreate()
            return
        }
        viewPausePending = false
        ui.removeCallbacks(pauseView)
        canvas.onResume()
        paperTilt.onResume()
        if (chromeShown) boardController?.resume()
        startBrushLab()
        saves.drain()
        inFront = true
        val held = ArrayList(whenInFront); whenInFront.clear()
        held.forEach { it() }
    }

    override fun onPause() {
        inFront = false
        JoyBrushEvents.touching = false
        // A stroke under the finger is kept, and the save further down has it. Said outright: stopping the boards below
        // also finishes it today, but only as a side effect of clearing the tile, and Android's cancel would discard it.
        if (::canvas.isInitialized) canvas.liftInterruptedStroke()
        if (drewThisVisit && !benchMode) { drewThisVisit = false; JoyBrushEvents.drew() }   // BOT5-d: the app counts a first drawing
        if (chatMade) roomChat?.onPause()
        docBoardsRef?.front(false)
        activeBench?.screen("paused")
        activeBench?.abortSelect()
        paperTilt.onPause()
        boardController?.stop()
        popovers.close()
        lapse?.paused()
        stopBrushLab()
        // GLSurfaceView DEFERS a GL event that was queued before its GL thread is paused until the
        // next resume — and after a force-stop there is no next resume, so the autosave would never
        // happen at exactly the moment it matters. So the readback is asked for FIRST and the view
        // is paused once it has answered, with a timeout so a GL thread that never answers cannot
        // keep the GPU awake in the background.
        viewPausePending = true
        ui.removeCallbacks(pauseView)
        ui.postDelayed(pauseView, PAUSE_FALLBACK_MS)
        // A request, never a skipped call: if another save is running this one waits behind it and
        // the view stays running until the queue is empty (see [pauseViewIfDrained]).
        // Register before queuing: an existing copy/export/save can delay beginSave.
        if (!benchMode && workingSaveAllowed) {
            workingFile()?.let { pauseSaveHandoff.requested(it.absoluteFile.normalize().path) }
        }
        saves.request(SaveReason.IDLE, SaveDest.Working)
        // That save did not start (another is being written, or it waits for a stroke): it will start when the view no
        // longer draws, so the picture is read for it now (JbCanvasView.keepPausePicture; JBX-37).
        // The same for a save being written from only the changed tiles: should the file not stand in for the rest, it
        // reads the whole drawing again, and by then the view may no longer draw.
        if (!benchMode && workingSaveAllowed && (saves.pending > 0 || workingSparseInFlight)) canvas.keepPausePicture()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("touched", touched)
        outState.putBoolean("owed_to_studio", owedToStudio || goingToStudio)
        outState.putString("staged_to_save", stagedToSave)
        outState.putString("camera_shot", cameraShot?.path)
        // The place on the page: Android may end the app while it is behind another, and coming back must not move it.
        // A kept place not yet put back (still loading) is kept again.
        val place = keptView ?: if (::canvas.isInitialized && !loadingDrawing) canvas.view.let { floatArrayOf(it.zoom, it.rotation, it.panX, it.panY) } else null
        if (place != null) { outState.putFloatArray("view", place); outState.putString("view_of", keptViewOf ?: workingPath()) }
        pendingBoardExport?.let { outState.putBundle("board_export",cc.joycreator.joybrush.android.board.BoardExportCoordinator.save(it)) }
        pendingPng?.let { target ->
            outState.putString("png_document", target.documentId)
            outState.putString("png_board", target.boardId)
            outState.putString("png_frame", target.frameId)
            outState.putBoolean("png_paper", target.includePaper)
            outState.putBoolean("png_whole", target.boardId == null)
            outState.putBoolean("png_layered", target.layered)
            outState.putBoolean("png_svg", target.svg)
            outState.putBoolean("png_psd", target.psd)
            outState.putString("png_format", target.format.name)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (chatMade) roomChat?.onDestroy()
        WorkingFileOwners.release(this)
        penTrickAdapter.stop()
        activeBench?.screen("closed"); activeBench?.abortSelect(); activeBench = null
        if (benchMode) cc.joycreator.joybrush.android.bench.SelectPaintBench.bringIn = null
        JoybotHands.detach(joybotEnv)
        unibrush?.close(); unibrush = null
        brushImports.destroy()
        selection?.detach(); selection = null
        boardBackdrop?.close(); boardBackdrop=null
        boardExports.dismiss()
        boardController?.stop()
        // A save already asked the canvas for the picture and the frame that reads it has not run: let it, while the
        // graphics still exist (Android building the screen again pauses, stops and destroys in one go; JBX-37).
        if (::canvas.isInitialized && (saves.busy || saves.pending > 0)) canvas.settleForClosing()
        destroyed = true
        unopenedDialog?.dismiss(); unopenedDialog = null
        restoreSaveWait?.close(); restoreSaveWait = null
        lapse?.close(); lapse = null
        if (::canvas.isInitialized) canvas.onPaperBackdropChanged = null
        ui.removeCallbacks(iconCheck)
        iconCheckPending = false
        paperPreviewRevision++
        paperPreviewWorker.shutdownNow()
        ui.removeCallbacks(idleSave)
        recoveryTimeout?.let { ui.removeCallbacks(it) }
        stopBrushLab()
        // In-flight writes and their request watchdogs finish normally; no new old-screen saves.
        fileIo.execute { recovery.close(); cc.joycreator.joybrush.android.library.DrawingLibrary.held(this, null) }
        saves.drain() // Closed-screen Open requests release their private staging files.
        super.onDestroy()
    }

    // ── the chrome (JB-2.01) ────────────────────────────────────────────────
    //
    // Infinite Painter's lesson, in Joy Creator's clothes: Home, Undo and Redo top-left; the reference pin and ⋯ top-right;
    // a slim tool strip on one edge with the recent-colour hair beside it; everything else is the picture. Guides and
    // Layers join the top bar when their rows land — a button that does nothing is worse than none.

    private fun buildOverlays(): FrameLayout {
        val overlays = FrameLayout(this)
        popovers = Popovers(kit, overlays).apply {
            topInsetPx = kit.dpi(TOP_RESERVE_DP) - kit.dpi(6f)
            endInsetPx = { if (this@JoyBrushActivity::column.isInitialized) column.edgeInsetPx(columnOpen) else 0 }   // TAB-b: not while it floats
            onSheetMoved = { overlays.post { placeStrip() } }
            sheetStripPx = {   // JBO-7: the strip, and on the right the open layer column it stands beside
                if (!this@JoyBrushActivity::strip.isInitialized || !strip.isShown) 0
                else strip.width + if (placement.edge == StripPlacement.Edge.RIGHT) column.edgeInsetPx(columnOpen) else 0
            }
            onOpenChanged = { backWatch.sync(); startLineAllowed() }
        }
        ring = EyedropperRingView(this)

        // The drag readout sits under everything else, in the middle of the screen.
        hud = ValueHud(kit)
        overlays.addView(hud, FrameLayout.LayoutParams(MATCH, MATCH))

        // JBX-07: the zoom percent while pinching, and a tap back to 100% (the page stays where the eye is).
        zoomReadout = ZoomReadoutView(kit, ::wholePageShows, ::showWholePage) {
            canvas.view.setZoomAbout(canvas.width / 2f, canvas.height / 2f, 1f)
            canvas.requestRender(); canvas.onViewMoved?.invoke()
        }
        overlays.addView(zoomReadout, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = kit.dpi(96f)
        })

        // ── the top bar ──
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val home = TopButton(kit, JbIcon.HOME, "Home — your drawing is kept").apply { setOnClickListener { leave() } }
        if (studioReturn != null) {   // STU-w-paintframe: from Studio, home is Studio, and the button says so
            androidx.core.content.ContextCompat.getDrawable(this, com.fadcam.studiokit.R.drawable.ic_send_to_studio)?.mutate()?.let { home.faces = it to it }
            kit.label(home, "Back to Studio")
            home.setOnClickListener { leavingByHome = true; goHome() }
        }
        undoBtn = TopButton(kit, JbIcon.UNDO, "Undo (or tap with two fingers)").apply { setOnClickListener { canvas.undo() } }
        redoBtn = TopButton(kit, JbIcon.REDO, "Redo (or tap with three fingers)").apply { setOnClickListener { canvas.redo() } }
        guidesBtn = TopButton(kit, JbIcon.GUIDES, "Tools — boards, rulers and guides").apply { setOnClickListener { toolsPanel(this) } }
        joybotBtn = TopButton(kit, JbIcon.GUIDES, "Joybot — ask it to add layers, frames, set the brush or draw a shape").apply {
            // Joybot's own art lives in the app (the Studio's button uses it): regular face, smiling while pressed.
            fun face(name: String) = resources.getIdentifier(name, "drawable", packageName).takeIf { it != 0 }?.let { androidx.core.content.ContextCompat.getDrawable(this@JoyBrushActivity, it)?.mutate() }
            val neutral = face("joybot_neutral"); val smile = face("joybot_smile")
            if (neutral != null && smile != null) faces = neutral to smile
            tag = "joybot_button"   // big pop-ups (the app's dialog kit, JoybotOpen.BUTTON_TAG): he flies out of here
            // BOT-g1 (owner, 12-27): his chat, with every row of the old menu in it ([menuCard]). Over the lock screen the chat
            // may not open (it holds what was said before), so there the same rows stand in a panel.
            setOnClickListener { if (lockedSketch) lockedMenu(this) else openJoybotChat() }
            // JB-0.06's hidden door moved here with the ⋯ button: hold Joybot for the pen diagnostics.
            setOnLongClickListener { toggleDiagnostics(); true }
        }
        pinBtn = TopButton(kit, JbIcon.PIN, "Pin a reference picture — hold for its options").apply {
            setOnClickListener { pinTapped() }
            setOnLongClickListener { referenceMenu(); true }
        }
        layersBtn = TopButton(kit, JbIcon.LAYERS, "Layers").apply { setOnClickListener { setColumnOpen(!columnOpen) } }
        val touch = kit.dpi(ChromeKit.TOUCH_DP)
        for (b in listOf(home, undoBtn, redoBtn)) topBar.addView(b, LinearLayout.LayoutParams(touch, touch))
        topBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        // Joybot takes the top-right corner (owner's pick, 12-04).
        for (b in listOf(guidesBtn, pinBtn, layersBtn, joybotBtn)) topBar.addView(b, LinearLayout.LayoutParams(touch, touch))
        topButtons.addAll(listOf(home, undoBtn, redoBtn, guidesBtn, pinBtn, layersBtn, joybotBtn))

        // "Done" for adjusting guides: a pill at the top centre while the handles are out.
        guideDone = pillButton("Done", "Finish moving the guides") { setAdjustingGuides(false) }.apply { visibility = View.GONE }
        overlays.addView(guideDone, FrameLayout.LayoutParams(WRAP, dp(40), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = kit.dpi(6f)
        })
        overlays.addView(topBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP).apply {
            val m = kit.dpi(6f)
            setMargins(m, m, m, 0)
        })
        // EVD-i: while the screen records, a pill under the top bar (the bar's middle is too narrow on a phone).
        if (JbScreenRecorder.installed()) {
            val pill = cc.joycreator.joybrush.android.chrome.RecordingPill(kit)
            overlays.addView(LinearLayout(this).apply {
                addView(pill.pause, LinearLayout.LayoutParams(WRAP, MATCH).apply { marginEnd = kit.dpi(6f) })
                addView(pill, LinearLayout.LayoutParams(WRAP, MATCH))
            }, FrameLayout.LayoutParams(WRAP, kit.dpi(ChromeKit.TOUCH_DP), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = kit.dpi(6f + ChromeKit.TOUCH_DP + 6f)
            })
        }

        // ── the tool strip ──
        strip = ToolStripView(kit, stripHost)
        recentBar = strip.recentBar.apply {
            setOnPick { argb ->
                canvas.colorArgb = argb
                // As the eyedropper and the swatch do: with lines selected, a colour is for them.
                if (linesSelected()) recolourSelection(argb)
                refreshColour()
            }
        }
        strip.swatch.setOnTouchListener(ColourPillTouch())
        strip.edge = placement.edge
        overlays.addView(strip, FrameLayout.LayoutParams(WRAP, WRAP))
        canvas.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) ui.post { fitPageAgain() } }
        overlays.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) overlays.post { placeStrip() }
        }
        strip.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) strip.post { placeStrip() }
        }

        // ── the layer column (JB-2.04), on the right edge under the top bar ──
        column = LayerColumnView(kit, columnHost)
        column.visibility = View.GONE
        column.onPlaced = { placeStrip() }   // TAB-b: floated off the edge or docked again
        column.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->   // a layer more or less: the strip under it
            if (top != oldTop || bottom != oldBottom) strip.post { placeStrip() }
        }
        overlays.addView(column, FrameLayout.LayoutParams(column.widthPx, WRAP, Gravity.TOP or Gravity.END).apply {
            topMargin = kit.dpi(TOP_RESERVE_DP)
            bottomMargin = kit.dpi(8f)
        })

        // ── the hidden pen diagnostics (JB-0.06), under the top bar ──
        diag = PenDiagnosticsView(this)
        diagBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        diagBox.addView(diag, LinearLayout.LayoutParams(WRAP, WRAP))
        val copyBtn = pillButton("Copy report", "Copy the pen diagnostics to the clipboard") { copyReport() }
        diagBox.addView(copyBtn, LinearLayout.LayoutParams(WRAP, dp(40)))
        // JB-2.20b: draws a 27-mode test drawing on this screen's GPU and compares it with the export.
        val blendBtn = pillButton("Blend check", "Check that this screen mixes layers the way the export does") {
            toast("Checking all 27 blend modes…")
            canvas.runBlendCheck { toast(it) }
        }
        diagBox.addView(blendBtn, LinearLayout.LayoutParams(WRAP, dp(40)))
        overlays.addView(diagBox, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = kit.dpi(TOP_RESERVE_DP)
        })

        buildTilt(overlays)
        return overlays
    }

    /** What the strip asks of the screen. The strip only reports; the values live in [tools] and the canvas. */
    private val stripHost = object : ToolStripView.Host {
        override fun toolTapped(slot: ToolSlot, anchor: View) {
            // K8/K22: while lines are selected, the strip's Brush button re-brushes them.
            if (slot == ToolSlot.BRUSH && linesSelected()) { restyleSelectionBrush(); return }
            // With Select in the hand, the first tap on a brush takes the brush back.
            if (selectInHand || fillInHand || cloneInHand) { leaveSelect(); leaveFill(); tools = tools.activate(slot); applyTool(); return }
            // First tap takes the tool up; a tap on the tool already in the hand opens its brushes (Infinite Painter's way).
            if (tools.active == slot) openBrushes(slot) else { tools = tools.activate(slot); applyTool() }
        }

        override fun toolHeld(slot: ToolSlot, anchor: View) {
            // Holding the tool takes it up and opens its brush's settings, as holding that brush in the drawer does (owner,
            // 2026-10-23: tap, then hold in the drawer, was two steps for the commonest edit).
            if (selectInHand) leaveSelect()
            leaveFill()
            if (tools.active != slot) tools = tools.activate(slot)
            applyTool()
            popovers.close()
            val id = tools.current?.brushId
            brushes.firstOrNull { it.id == id }?.let { openSettings(it) } ?: openBrushes(slot)
        }

        override fun selectTapped(anchor: View) {
            val sel = selection ?: return
            placing.forget()   // asked for by hand, also while a photo is being placed: it stays
            if (selectInHand) { sel.showSettings(anchor); return }   // tapped again: its Settings
            popovers.close()
            leaveFill()
            selectInHand = true
            sel.selectToolInHand = true
            strip.showSelect(shown = true, chosen = true)
            applyTool()
        }

        override fun fillTapped(anchor: View) {
            // JB-2.06b: the paint bucket. Tapping it again puts it down; the brush that was in the hand is still there.
            popovers.close()
            if (fillInHand) { leaveFill(); applyTool(); return }
            if (selectInHand) leaveSelect()
            leaveClone()
            fillInHand = true
            strip.showFill(shown = true, chosen = true)
            applyTool()
            toast(if (bucketSettings.gradient) "Gradient fill: drag across where it should run, or tap a shape. Hold the bucket for its settings."
                  else "Paint bucket: tap inside a closed shape to fill it. Drag to move the page. Hold it for gradients.")
        }

        override fun fillHeld(anchor: View) {
            // GOTO-a: holding a tool opens its settings; the bucket comes into the hand too.
            takeFill()
            openBucketSettings(anchor)
        }

        override fun textTapped(anchor: View) = openText()

        override fun cloneTapped(anchor: View) {
            // GOTO-e: clone and heal. Tapping it again puts it down; the brush that was in the hand is still there.
            popovers.close()
            if (cloneInHand) { leaveClone(); applyTool(); return }
            takeClone()
            loadCloneSettings()
            toast(when {
                !cloneSettings.needsSource -> "Spot heal: tap a spot or brush over a scratch. Hold the button for Clone and Heal."
                cloneSource == null -> "${if (cloneSettings.mode == cc.joycreator.joybrush.android.heal.CloneSettings.Mode.HEAL) "Heal" else "Clone"}: long-press where to copy from, then brush. Hold the button for its settings."
                else -> "Brush to copy from the marked source. Long-press to set a new one."
            })
        }

        override fun cloneHeld(anchor: View) {
            if (!cloneInHand) takeClone()
            openCloneSettings(anchor)
        }

        override fun brushKind() = (if (tools.active == ToolSlot.BRUSH) canvas.preset else brushOnButton)?.let { cc.joycreator.joybrush.core.chrome.BrushShelf.kindOf(it) }
        override fun sizeNow(): Float = tools.current?.sizePx ?: 12f
        override fun opacityNow(): Float = tools.current?.opacity ?: 1f
        override fun zoom(): Float = canvas.view.zoom

        /** The size a weight drag started from, while it drags selected lines (their weight scales by the ratio). */
        private var weightBasePx: Float? = null

        override fun sizeDragged(px: Float, done: Boolean) {
            val picked = selection?.tool
            if (picked != null && linesSelected()) {
                // K8/K22: the strip's width control scales the selected lines' weight; the brush's own size is not touched.
                val base = weightBasePx ?: (tools.current?.sizePx ?: px).also { weightBasePx = it }
                picked.reweight(if (base > 0f) px / base else 1f, done)
                if (done) { weightBasePx = null; hud.hide(); picked.listener?.selectionChanged() } else hud.showSize(px, canvas.view.zoom)
                return
            }
            tools = tools.withSize(px)
            if (done) { hud.hide(); applyTool() } else { hud.showSize(tools.current?.sizePx ?: px, canvas.view.zoom); showStripValues() }
        }

        // The brush button's drag (owner, 12-04): up/down is the brush's size as the size button does it, sideways the
        // swatch's own eyedropper. Not while lines are selected (the button re-brushes them then).
        override fun brushDragAllowed(): Boolean = !linesSelected()

        override fun brushSizeDragged(px: Float, done: Boolean) {
            tools = tools.withSize(px)
            if (done) { hud.hide(); applyTool() }
            else { hud.showSize(tools.current?.sizePx ?: px, canvas.view.zoom, BRUSH_DRAG_SIZE_HINT); showStripValues() }
        }

        private val pickAt = IntArray(2)

        override fun brushPickMoved(rawX: Float, rawY: Float, finger: Boolean) {
            canvas.getLocationOnScreen(pickAt)
            hud.showHint(BRUSH_DRAG_COLOUR_HINT)
            canvas.dragEyedropMove(rawX - pickAt[0], rawY - pickAt[1], finger = finger)
        }

        override fun brushPickEnded(take: Boolean) {
            hud.hide()
            // Lifting takes the colour through canvas.onColorPicked (recents, refresh) as the swatch's drag does.
            canvas.dragEyedropEnd(take)
        }

        override fun opacityDragged(value: Float, done: Boolean) {
            tools = tools.withOpacity(value)
            if (done) { hud.hide(); applyTool() } else { hud.showOpacity(canvas.strokeColor, tools.current?.opacity ?: value); showStripValues() }
        }

        override fun sizeTapped(anchor: View) {
            // The same selection-weight slider the floating row opens.
            val sel = selection
            if (sel != null && linesSelected()) sel.showWeightSlider(anchor) else sizeSlider(anchor)
        }
        override fun opacityTapped(anchor: View) = opacitySlider(anchor)

        override fun stripDropped(cx: Float, cy: Float) {
            val o = overlaysView
            val w = (o.width - o.paddingLeft - o.paddingRight).toFloat()
            val free = freeHeight()
            placement = StripPlacement.dropAt(cx - o.paddingLeft, cy - o.paddingTop - kit.dp(TOP_RESERVE_DP), w, free, strip.height.toFloat())
            strip.edge = placement.edge
            prefs.edit().putString(PREF_STRIP, placement.encode()).apply()
            strip.post { placeStrip() }
        }
    }

    /** The height the strip may travel in: the screen less the top bar and a small bottom margin. */
    private fun freeHeight(): Float {
        val o = overlaysView
        return (o.height - o.paddingTop - o.paddingBottom).toFloat() - kit.dp(TOP_RESERVE_DP) - kit.dp(8f)
    }

    /** Puts the strip where [placement] says: hugging its edge, at its fraction of the free height. */
    private fun placeStrip() {
        if (!::strip.isInitialized || strip.height == 0) return
        strip.room = freeHeight().toInt().coerceAtLeast(0)          // short windows fold it into two columns
        val lp = strip.layoutParams as FrameLayout.LayoutParams
        val g = Gravity.TOP or (if (placement.edge == StripPlacement.Edge.LEFT) Gravity.START else Gravity.END)
        var top = (kit.dp(TOP_RESERVE_DP) + placement.topPx(freeHeight(), strip.height.toFloat())).toInt()
        // An open bottom sheet (a brush's settings) is see-through: a strip it covers shows through and reads as lying on
        // it. The strip moves up to end above the sheet, as far as the top bar allows, and goes back when it closes.
        popovers.sheetTopPx()?.let { sheetTop ->
            val highest = kit.dpi(TOP_RESERVE_DP)
            val room = sheetTop - kit.dpi(6f) - strip.height
            if (top > room) top = maxOf(highest, room)
        }
        // A strip on the right shares the edge with the open layer column: under it when there is room, else beside it.
        val columnTakes = column.edgeInsetPx(columnOpen)
        var end = 0
        if (placement.edge == StripPlacement.Edge.RIGHT && columnTakes > 0) {
            val o = overlaysView
            val gap = kit.dp(6f)
            val lowest = popovers.sheetTopPx()?.let { it - o.paddingTop - gap } ?: ((o.height - o.paddingTop - o.paddingBottom).toFloat() - kit.dp(8f))
            val columnTop = column.top - o.paddingTop + column.translationY
            val stand = StripPlacement.besideColumn(top.toFloat(), strip.height.toFloat(), kit.dp(TOP_RESERVE_DP), lowest,
                columnTop - gap, columnTop + column.height + gap)
            top = Math.round(stand.top)
            if (stand.aside) end = columnTakes
        }
        if (lp.gravity != g || lp.topMargin != top || lp.marginEnd != end) {
            lp.gravity = g
            lp.topMargin = top
            lp.marginEnd = end
            strip.layoutParams = lp
        }
        // The tilt pad takes the bottom corner on the side the strip is not on; on the right it steps aside of the open layer column.
        val padLeft = placement.edge == StripPlacement.Edge.RIGHT
        if (::tiltPad.isInitialized) tiltPad.dock(left = padLeft, endInsetPx = if (padLeft) 0 else columnTakes)
        // On the Invisible backing the strip's marks read the picture where the strip now sits.
        if (kit.stripInvisible) checkIcons()
    }

    /**
     * The tool in the hand goes to the canvas: its brush at its remembered size and opacity. Saved at once, so a tool is
     * never lost to a force-stop.
     */
    private fun initializeUnibrush() {
        if (!UnibrushActivation.SHIPPING_ENABLED) return
        val port = (canvas as Any) as? UnibrushCanvasPort ?: return
        val controller = UnibrushHostController(this, kit, canvas, port, prefs, popovers, brushPreviews,
            shippedBrushes, { placement.edge == StripPlacement.Edge.RIGHT },
            libraryChanged = { catalogBrushes = it; rebuildBrushList() },
            takeUp = { picked ->
                val before = tools
                try { tools = tools.pick(picked); applyTool() }
                catch (error: Exception) { tools = before; throw error }
            }, refusal = ::toast)
        unibrush = controller
        controller.say = { text, action, onAction -> selectUi.say(text, action, onAction) }
        // BRUSH-UI §L: Unibrush's test stroke on the same live stage as every other brush.
        controller.stageFactory = { shown ->
            val st = BrushStage(shown)
            object : cc.joycreator.joybrush.android.chrome.UnibrushHostController.Stage {
                override val view: View get() = st.view
                override fun redrawSoon() = st.redrawSoon()
                override fun clear() = st.clear()
                override fun test() = drawTestSheet()
                override fun penReading(cb: ((Float, Float, Float) -> Unit)?) { st.canvasView.onPenReading = cb }
            }
        }
        // TAB-1 K10: Unibrush's settings stand beside the brush panel too, when it stands open.
        controller.settingsHost = object : cc.joycreator.joybrush.android.chrome.UnibrushHostController.SettingsHost {
            override fun show(view: View, onClosed: () -> Unit): Boolean {
                if (brushDock == null) return false
                dockBrushSettings(view, onClosed)
                return true
            }
            override fun close() = closeSettingsDock()
        }
        controller.start { loaded ->
            if (!loaded || !restoreCatalogTools) return@start
            val restored = ToolMemory.decode(pendingCatalogTools, brushes)
            val wanted = restored.presetFrom(tunedBrushes())
            fun restore() {
                tools = restored; catalogToolsPending = false; pendingCatalogTools = null
                applyLateTool()
            }
            if (wanted != null && controller.isFamily(wanted)) controller.select(wanted) { restore() }
            else restore()
        }
    }

    private fun chooseDrawerBrush(picked: BrushPreset, settings: Boolean) {
        restoreCatalogTools = false; pendingCatalogTools = null; catalogToolsPending = false
        val controller = unibrush
        if (controller != null && controller.isFamily(picked)) {
            controller.select(picked) { ready ->
                tools = tools.pick(ready); applyTool()
                if (settings) controller.openSettings() else popovers.close()
            }
        } else {
            controller?.cancelSelection()
            tools = tools.pick(picked); applyTool()
            if (!settings && cc.joycreator.joybrush.core.chrome.BrushShelf.tooDarkToHighlight(picked, canvas.strokeColor))
                selectUi.say("This colour is dark for a highlighter.", "Use yellow") {
                    canvas.colorArgb = cc.joycreator.joybrush.core.chrome.BrushShelf.HIGHLIGHTER_YELLOW; refreshColour()
                }
            if (settings) brushes.firstOrNull { it.id == picked.id }?.let { openSettings(it) }
            else popovers.close()
        }
    }

    /**
     * The brush in hand again after brushes that load late arrive. Never during a bench: the run has put its own brush on the
     * canvas by then, and with many brush files in the folder the saved one took its place (Note 9 12-22: a Wash run painted ink).
     */
    private fun applyLateTool() { if (!benchMode) applyTool() }

    private fun applyTool() {
        val tuned = tunedBrushes()
        val wanted = tools.presetFrom(tuned) ?: tuned.firstOrNull()
        val controller = unibrush
        if (wanted != null && controller != null && controller.isFamily(wanted) && !controller.isReady(wanted)) {
            val requested = tools
            controller.select(wanted) { if (tools == requested) applyTool() }
            return // Keep the current canvas pair until its replacement is fully prepared.
        }
        if (wanted != null && controller != null && !controller.isFamily(wanted)) controller.cancelSelection()
        // A brush from the person's folder brings its own tip pictures; any other lookup stays behind it.
        if (brushImports.owns(wanted)) canvas.brushPngs = brushImports.pngs(canvas.brushPngs)
        canvas.preset = wanted
        applyMediaChoices()
        showWaterGauge()
        canvas.editableLines = BrushLinePreferences(prefs).enabled(canvas.preset)
        strip.showTools(tools.slots.keys, if (selectInHand || fillInHand || cloneInHand) null else tools.active)
        showStripModeMarks(tuned)
        showStripValues()
        // Do not erase a saved user ID while its catalog/PNG owner is still loading (or refused).
        if (!catalogToolsPending && !importsPending) prefs.edit().putString(PREF_TOOLS, tools.encode()).apply()
    }

    private fun showStripValues() {
        val s = tools.current
        strip.showValues(s?.sizePx ?: 12f, canvas.strokeColor, s?.opacity ?: 1f)
        strip.showOpacity(canvas.preset?.engine != cc.joycreator.joybrush.core.brush.ENGINE_MEDIA)
    }

    /** Said once, the first time the drawer opens: a packaged brush that could not load is missing from it (just-works sweep). */
    private var unusableBrushesTold = false

    /** The brush drawer, opened on the shelf the tool's brush is on. Picking closes it at once (0 ms). */
    private fun openBrushes(slot: ToolSlot, shelf: BrushShelf.Kind? = null) {
        if (!unusableBrushesTold) {
            unusableBrushesTold = true
            BrushLibrary.unusableSentence()?.let { toast(it) }
        }
        val current = tools.current?.brushId
        val own = when (slot) {
            ToolSlot.SMUDGE -> BrushShelf.Kind.SMUDGE
            ToolSlot.ERASER -> BrushShelf.Kind.ERASERS
            ToolSlot.BRUSH -> brushes.firstOrNull { it.id == current }?.let { BrushShelf.kindOf(it) } ?: BrushShelf.Kind.ALL
        }
        // A shelf of one is a nearly empty drawer (seen on the Note 9): open on All until the tool's own shelf has a choice.
        val ownCount = BrushShelf.shelves(brushes).firstOrNull { it.first == own }?.second?.size ?: 0
        val start = shelf ?: if (ownCount >= 2) own else BrushShelf.Kind.ALL
        // TAB-1 K10 (owner, 11-15): on a wide window the brushes stand in a panel that stays open while you paint.
        if (resources.configuration.screenWidthDp >= BRUSH_DOCK_FROM_DP) {
            toggleBrushDock(start, current, openOnStart = shelf != null)
            return
        }
        val drawer = BrushDrawerView(kit, tunedBrushes(), start, current, onPick = { picked ->
            chooseDrawerBrush(picked, settings = false)
        }, onSettings = { held ->
            chooseDrawerBrush(held, settings = true)
        }, previews = drawerPreviewSource(), editableLines = { BrushLinePreferences(prefs).enabled(it) },
            onImport = { popovers.close(); askForBrushes() }, marks = cc.joycreator.joybrush.android.chrome.BrushMarks(this),
            onFinding = { on ->
                // The sheet stands clear of the keyboard itself; Android sliding the whole room up as well would hide it.
                if (on) window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
                popovers.sheetToTop(on)
                hideBehindFind(on)
            }, onRemoveSet = { name, set -> brushImports.removeSet(name, set) { reshowBrushes() } },
            canRemoveSet = { brushImports.canRemove(it) })
        // Full width on a phone (the Note 9 at its dense setting is ~548 dp); capped on a tablet so strokes stay readable.
        val keys = window.attributes.softInputMode
        popovers.showSheet(drawer, maxWidthDp = 600f, alignEnd = placement.edge == StripPlacement.Edge.RIGHT,
            onClosed = { brushSheetOpen = false; window.setSoftInputMode(keys); hideBehindFind(false) })
        brushSheetOpen = true
    }

    /** The brush drawer stands open (the phone's sheet; the tablet's panel is [brushDock]). */
    private var brushSheetOpen = false

    /** BIM-h: a set left the brushes, or came back: a drawer or panel standing open is shown again with what is there now. */
    private fun reshowBrushes() {
        if (brushSheetOpen) openBrushes(ToolSlot.BRUSH, BrushShelf.Kind.IMPORTED)
        else if (brushDock != null) { closeBrushDock(); openBrushes(ToolSlot.BRUSH, BrushShelf.Kind.IMPORTED) }
    }

    /** The drawer is glass: while it stands at the top to be typed in, the bar and the strip would show through its words. */
    private fun hideBehindFind(on: Boolean) {
        val views = if (columnOpen) listOf<View>(topBar, strip, hairline, column) else listOf<View>(topBar, strip, hairline)
        for (v in views) v.visibility = if (on) View.INVISIBLE else if (chromeShown) View.VISIBLE else View.GONE
    }

    private fun askForBrushes() { paintedSinceImport = false; brushImports.ask() }

    /**
     * BRA-1: brushes came in, so they are shown: the drawer opens on Imported with their set on top. Not over a stroke, a
     * panel or a sheet the person has gone on to meanwhile (a big set takes most of a minute).
     */
    private fun showArrivedBrushes() {
        if (paintedSinceImport || popovers.isOpen || settingsDock != null) return
        closeBrushDock()
        openBrushes(ToolSlot.BRUSH, BrushShelf.Kind.IMPORTED)
    }

    /** TAB-1 K10: the brush panel standing beside the tool rail; null while closed. */
    private var brushDock: LinearLayout? = null

    /**
     * TAB-1 K10: the brushes as a tall panel beside the rail that stays open while you paint: starred brushes and the
     * latest picks on top (Mine), the kinds down its left, hold a brush for its settings. The same brush button, or its
     * close, puts it away. Only on a wide window; the phone keeps its drawer.
     */
    private fun toggleBrushDock(start: BrushShelf.Kind, current: String?, openOnStart: Boolean = false) {
        val host = topBar.parent as? FrameLayout ?: return
        if (brushDock != null) { closeBrushDock(); return }
        popovers.close()
        lateinit var drawer: BrushDrawerView
        drawer = BrushDrawerView(kit, tunedBrushes(), start, current, onPick = { picked ->
            // Settings standing open follow the brush now in the hand.
            chooseDrawerBrush(picked, settings = settingsDock != null)
            drawer.markCurrent(picked.id)
        }, onSettings = { held ->
            chooseDrawerBrush(held, settings = true)
        }, previews = drawerPreviewSource(), editableLines = { BrushLinePreferences(prefs).enabled(it) },
            onImport = { askForBrushes() }, marks = cc.joycreator.joybrush.android.chrome.BrushMarks(this), tall = true, openOnStart = openOnStart,
            onRemoveSet = { name, set -> brushImports.removeSet(name, set) { reshowBrushes() } }, canRemoveSet = { brushImports.canRemove(it) })
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val r = dp(14).toFloat()
            kit.surface(this, floatArrayOf(r, r, r, r, r, r, r, r))
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(drawerText("Brushes", 13f).apply { setPadding(dp(10), 0, 0, 0); kit.title(this) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        // UI-JBRAND X/Cancel/Done: a live panel closes with a check, never an x.
        val close = drawerText("\u2713", 17f).apply {
            gravity = Gravity.CENTER
            setTextColor(kit.p.roomEnd)
            kit.label(this, "Done: put the brushes away")
            setOnClickListener { closeBrushDock() }
        }
        head.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        dock.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        dock.addView(drawer, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val right = placement.edge == StripPlacement.Edge.RIGHT
        host.addView(dock, FrameLayout.LayoutParams(dp(BRUSH_DOCK_DP), MATCH,
            Gravity.TOP or (if (right) Gravity.END else Gravity.START)).apply {
            topMargin = topBar.height.coerceAtLeast(dp(44))
            bottomMargin = dp(12)
            // Beside the rail, not over it.
            if (right) marginEnd = dp(BRUSH_DOCK_RAIL_GAP) else marginStart = dp(BRUSH_DOCK_RAIL_GAP)
        })
        brushDock = dock
        fitPaperBesidePanels()
        backWatch.sync()
    }

    /** Puts the standing brush panel away, and the settings beside it. */
    private fun closeBrushDock() {
        val dock = brushDock ?: return
        (dock.parent as? android.view.ViewGroup)?.removeView(dock)
        brushDock = null
        closeSettingsDock()
    }

    /** Size on a slider: a log scale, so a 2 px pen and a 400 px wash are both easy to set. */
    private fun sizeSlider(anchor: View) {
        val min = SizeOpacityDrag.MIN_SIZE
        val max = SizeOpacityDrag.MAX_SIZE
        val ratio = Math.log((max / min).toDouble())
        fun toSize(step: Int) = (min * Math.exp(ratio * step / SIZE_STEPS)).toFloat()
        fun toStep(size: Float) = (Math.log((size / min).toDouble()) / ratio * SIZE_STEPS).toInt()
        val start = tools.current?.sizePx ?: 12f
        valueSlider(anchor, "Size", SIZE_STEPS, toStep(start), { step -> sizeLabel(toSize(step)) }) { step, done ->
            tools = tools.withSize(toSize(step))
            if (done) applyTool() else showStripValues()
        }
    }

    private fun opacitySlider(anchor: View) {
        val start = Math.round((tools.current?.opacity ?: 1f) * 100)
        valueSlider(anchor, "Opacity", 100, start, { v -> "${v.coerceAtLeast(1)}%" }) { v, done ->
            tools = tools.withOpacity(v / 100f)
            if (done) applyTool() else showStripValues()
        }
    }

    private fun sizeLabel(px: Float): String = if (px >= 10f) "${Math.round(px)} px" else String.format(Locale.US, "%.1f px", px)

    /** A labelled slider in a popover beside [anchor]; [onValue] hears every move, and `done` when the finger lifts. */
    private fun valueSlider(anchor: View, title: String, max: Int, start: Int, label: (Int) -> String, onValue: (Int, Boolean) -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val name = drawerText(title, 13f).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }   // away from its number, right to left too
        val value = drawerText(label(start), 12f).apply { typeface = cc.joycreator.joybrush.android.chrome.JbType.mono(context) }
        head.addView(name, LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(value, LinearLayout.LayoutParams(WRAP, WRAP))
        val seek = SeekBar(this).apply {
            tintSlider(this)
            this.max = max
            progress = start
            kit.label(this, title)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    value.text = label(progress)
                    onValue(progress, false)
                }

                override fun onStartTrackingTouch(bar: SeekBar) {
                    // nothing to do
                }

                override fun onStopTrackingTouch(bar: SeekBar) = onValue(bar.progress, true)
            })
        }
        box.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(6), 0, dp(6), 0) })
        box.addView(seek, LinearLayout.LayoutParams(MATCH, dp(40)))
        popovers.show(box, anchor, Popovers.Side.BESIDE, widthDp = 220f)
    }

    // ── the ⋯ menu ──

    /**
     * Flatten, asking first about hidden layers the way Photoshop does, unless the person ticked "Remember my choice"
     * (Joybot, Layers: "Hidden layers on Flatten" changes it later).
     */
    private fun flattenAsking(anchor: View) {
        val pref = prefs.getString(PREF_FLATTEN_HIDDEN, "ask") ?: "ask"
        if (!canvas.hasHiddenLayers || pref != "ask") { canvas.flatten(discardHidden = pref == "discard"); return }
        var remember = false
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(drawerText("Some layers are hidden.", 13f).apply { setPadding(dp(12), dp(10), dp(12), dp(4)) })
        fun choose(discard: Boolean) {
            if (remember) prefs.edit().putString(PREF_FLATTEN_HIDDEN, if (discard) "discard" else "keep").apply()
            popovers.close(); canvas.flatten(discard)
        }
        box.addView(menuRow("Keep hidden layers", "Flatten what shows; hidden layers stay as they are") { choose(false) })
        box.addView(menuRow("Discard hidden layers", "Flatten what shows and delete the hidden layers. Undo brings them back",
            dot = kit.p.stateDestroy) { choose(true) })
        val rememberRow = menuRow("☐  Remember my choice", "Don't ask again. To change it later: Joybot, Layers, Hidden layers on Flatten") {}
        // A tick, not a choice: the question stays open for the answer (a menu's row closes the menu, so ticking it took the question away).
        rememberRow.setOnClickListener {
            remember = !remember
            (it as? android.widget.TextView)?.text = if (remember) "☑  Remember my choice" else "☐  Remember my choice"
        }
        box.addView(rememberRow)
        popovers.show(box, anchor, Popovers.Side.BESIDE, widthDp = 240f)
    }

    /** The ⋯ menu's two wash rows as the wet sheet reads them ([PREF_WASH_WAVE], [PREF_WASH_GRAIN]). */
    private fun applyWashTaste() {
        val s = cc.joycreator.joybrush.androidkit.gl.media.WetSheet
        canvas.setWashTaste(
            wave = when (prefs.getString(PREF_WASH_WAVE, "little")) { "even" -> 0.0; "wavy" -> s.WAVE_MORE; else -> s.WAVE_LITTLE },
            grain = when (prefs.getString(PREF_WASH_GRAIN, "half")) { "none" -> 0.0; "full" -> 1.0; else -> 0.5 })
        cc.joycreator.joybrush.core.media.WetStroke.lift =
            when (prefs.getString(PREF_WASH_LIFT, "little")) { "hardly" -> 0.03; "more" -> 0.5; "full" -> 1.0; else -> 0.2 }
        // Paper fibres (2026-11-17): off is the water as it always was. Not while a bench has set it for its own run.
        if (!benchMode) cc.joycreator.joybrush.androidkit.gl.media.PaperFibres.let { pf ->
            val level = prefs.getString(PREF_PAPER_FIBRES, "off")
            pf.on = level == "on" || level == "strong"
            pf.bleed = if (level == "strong") 2.0 else 1.0
            pf.strength = if (level == "strong") 1.3 else 1.0
        }
    }

    /**
     * A tall menu (the ⋯ menu, Tools) scrolls inside the room below its button instead of running off the edge of a
     * phone held sideways or a tablet's landscape screen.
     */
    private fun scrollingBelow(box: View, anchor: View): View {
        return object : android.widget.ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val at = IntArray(2).also { anchor.getLocationOnScreen(it) }     // read each time: the phone may turn under an open menu
                val room = resources.displayMetrics.heightPixels - (at[1] + anchor.height) - dp(48)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxOf(room, dp(200)), MeasureSpec.AT_MOST))
            }
        }.apply { isVerticalScrollBarEnabled = true; addView(box) }
    }

    /** A small grey heading over a group of menu rows. */
    private fun menuHeading(box: LinearLayout, title: String) = box.addView(drawerText(title, 10.5f).apply {
        // UI-JBRAND: mono caps with wide tracking, or words on a brush underline (Look sheet).
        setTextColor(kit.p.drawerDim); cc.joycreator.joybrush.android.chrome.JbType.heading(this, title, kit.look)
    }, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(10), dp(10), dp(10), dp(2)) })

    /**
     * JBR-d: Joybot's chat inside JoyBrush where the window has a panel's place (the app's RoomChat, as in the other
     * rooms), else his own screen; null when the app installed no host (then the chat screen, as before).
     */
    private val roomChat: cc.joycreator.joybrush.android.chrome.JbRoomChat.Chat? by lazy {
        cc.joycreator.joybrush.android.chrome.JbRoomChat.host()?.attach(this, { joybotStepped() }, { backWatch.sync() })
    }

    /**
     * Back closes what stands over the drawing first: Joybot's chat (JBR-d), then an open menu or panel. The app opts into
     * Android 13's back callbacks (enableOnBackInvokedCallback), so there [onBackPressed] is never called and Back would
     * end JoyBrush, losing an unsaved drawing (tablet queue 91 with the chat; 12-10 with a menu). [BackWatch] holds a Back
     * step only while something is open, so with nothing open Back leaves as usual. Older Androids use [onBackPressed].
     */
    private val backWatch: cc.joycreator.joybrush.android.chrome.BackWatch by lazy {
        cc.joycreator.joybrush.android.chrome.BackWatch(
            anyOpen = { lapse?.isOpen == true || brushDock != null || settingsDock != null || (chatMade && roomChat?.isOpen() == true) || popovers.isOpen || workingSaveNotice.unsaved || owesASave() || exportsOwed > 0 || backSends() },
            closeOne = { closeOneOver() || run { goBack(); true } },
            register = register@{ step ->
                if (android.os.Build.VERSION.SDK_INT < 33) return@register null
                val cb = android.window.OnBackInvokedCallback { step() }
                onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
                cb
            },
            unregister = { token ->
                if (android.os.Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.unregisterOnBackInvokedCallback(token as android.window.OnBackInvokedCallback)
            })
    }

    /**
     * Home and Back. Leaving ends this screen, so while the drawing cannot be saved (a full phone) the marks on it would
     * go with it: the person chooses (FULL-1).
     */
    private fun owesASave(): Boolean = changes > 0 && workingSaveAllowed && !benchMode

    /** STU-w-paintframe: Studio waits for what was painted on its picture. */
    private fun sendsToStudio(): Boolean = studioReturn != null && !studioRefused && (owedToStudio || goingToStudio)

    /** Back sends the paint over a frame. One picture of Studio's would be REPLACED, so there only the button that says so sends. */
    private fun backSends(): Boolean = studioItem == null && sendsToStudio()

    private fun goBack() {
        leavingByHome = false
        if (studioItem == null) goHome() else leave()
    }

    /** A drawing that came from Studio takes what was painted back there first. */
    private fun goHome() {
        if (goingToStudio) return
        val doc = canvas.boardDocument
        if (!sendsToStudio() || exportsOwed > 0 || (workingSaveNotice.unsaved && !marksAreSafe()) || doc == null) { leave(); return }
        if (owesASave()) saves.request(SaveReason.IDLE, SaveDest.Working)   // the drawing itself stays in JoyBrush
        val page = doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id
        startSendToStudio(doc, page, prefs.getBoolean(PREF_EXPORT_WITH_PAPER, true))?.let { refusedByStudio(); toast(it) }
    }

    private fun refusedByStudio() {
        owedToStudio = owedToStudio || goingToStudio
        goingToStudio = false
        studioRefused = true
        backWatch.sync()
    }

    /** [changes] as it was when a copy of the drawing was last saved, which then holds everything up to there; -1 for none. */
    private var copiedAt = -1

    /** A newer app's file lies in this drawing's place, and every mark is in an earlier save or a copy. */
    private fun marksAreSafe(): Boolean = workingSaveNotice.newer && (changes == 0 || changes == copiedAt)

    private fun leave() {
        if (exportsOwed > 0) {
            leaveAfterExport = true
            toast("Still making your export. It finishes first, then this screen closes.")
            return
        }
        if (!workingSaveNotice.unsaved) {
            // Saved first: a save that fails only once the screen is gone would take the marks with it.
            if (!owesASave()) finish()
            else if (!leaveWhenSaved) { leaveWhenSaved = true; saves.request(SaveReason.IDLE, SaveDest.Working) }
            return
        }
        val newer = workingSaveNotice.newer
        // Nothing was drawn since the last good save, or a copy holds it.
        if (marksAreSafe()) { finish(); return }
        val ask = cc.joycreator.joybrush.android.chrome.JbPopups.ask(this, cc.joycreator.joybrush.android.chrome.JbAsk.Kind.WARN)
            .title("Your newest marks aren't saved")
            .negative("Leave anyway") { finish() }
        if (newer) ask.message("If you leave, they are lost. " + workingSaveNotice.remedy).positive("Save a copy") { askWhereToSave() }.neutral("Stay")
        else ask.message("The drawing can't be saved just now. If you leave, those marks are lost. " + workingSaveNotice.remedy).positive("Stay")
        ask.show()
    }

    /** Closes one thing over the drawing (the chat first, then a menu); false when nothing was open. */
    private fun closeOneOver(): Boolean {
        if (lapse?.back() == true) return true
        if (chatMade && roomChat?.back() == true) return true
        if (popovers.isOpen) { popovers.close(); return true }
        // JBW-1: Back with the standing panels open (a tablet, a phone sideways) left JoyBrush.
        if (settingsDock != null) { closeSettingsDock(); return true }
        if (brushDock != null) { closeBrushDock(); return true }
        return false
    }

    /** JB-TIMELAPSE: small pictures of the board in hand while it is painted, and looking back through them. */
    private var lapse: cc.joycreator.joybrush.android.timelapse.TimeLapse? = null
    private val lapseHost = object : cc.joycreator.joybrush.android.timelapse.TimeLapse.Host {
        override fun file() = workingFile()
        override fun boardInHand() = boardController?.selectedBoardId ?: canvas.boardDocument?.boards?.singleOrNull()?.id
        override fun keeps() = prefs.getBoolean(PREF_TIMELAPSE, true)
        override fun title() = joybotEnv.drawingName() ?: canvas.boardDocument?.name ?: "Drawing"
        override fun stage(title: String) = cc.joycreator.joybrush.android.board.FolderExport.stage(cacheDir, title)
        override fun say(words: String) { if (!destroyed) toast(words) }
        override fun openChanged() {
            overlaysView.importantForAccessibility = if (lapse?.isOpen == true) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            backWatch.sync()
        }
        override fun film(made: File, seconds: Int) {
            if (cc.joycreator.joybrush.android.board.FolderExport.on(applicationContext, prefs.getBoolean(PREF_EXPORT_TO_FOLDER, true))) { fileInFolder(made, "Saved a video of $seconds seconds"); return }
            if (destroyed) { prefs.edit().putString(PREF_STAGED, made.path).apply(); return }   // asked about when JoyBrush opens again
            stagedToSave = made.path
            if (inFront) askWhereForStaged(null) else whenInFront += { askWhereForStaged(null) }
        }
    }

    /** Joybot finished a step while JoyBrush stayed in front: show what he changed (layers, brush, frames). */
    private fun joybotStepped() {
        if (destroyed) return
        applyTool()
        canvas.requestRender()
    }

    /** Opens Joybot's chat, with [starter] words in its message box (nothing is sent). */
    private fun openJoybotChat(starter: String? = null) {
        if (refuseWhileLocked()) return
        val i = Intent().setClassName(packageName, "com.fadcam.ui.faditor.ai.ChatAssistantActivity").putExtra("chat_room", "JOYBRUSH")
        if (!starter.isNullOrBlank()) i.putExtra("chat_starter_text", starter)
        val chat = roomChat
        if (chat != null) { chatMade = true; chat.open(joybotBtn, i); backWatch.sync() } else startActivity(i)
    }

    /** JBX-11: whether the ⋯ menu's Advanced fold is open (kept while the menu redraws itself). */
    private var moreAdvancedOpen = false

    /** The rows over the lock screen, where Joybot's chat may not open: the same rows, in a panel under his button. */
    private fun lockedMenu(anchor: View, open: cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group? = cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.BRUSH) {
        popovers.close()
        val rows = menuCard(open, { lockedMenu(anchor, it) }, { it() })
        // Joybot is red here too while the app records, and his chat, where Stop stands first, may not open.
        JoyBrushEvents.stopper()?.let { stop ->
            (rows as? LinearLayout)?.addView(menuRow("Stop recording", "Stop what is being recorded; it is kept in your Library", dot = kit.p.stateDestroy) { stop.run() }, 0)
        }
        popovers.show(scrollingBelow(rows, anchor), anchor, Popovers.Side.BELOW, widthDp = 288f)
    }

    /**
     * Everything the old ⋯ menu held, as a part of Joybot's conversation (BOT-g1; the groups are UI-JBRAND's): the group tiles,
     * four to a row, and under them the rows of the [open] one (none yet: only the tiles). A tile calls [show] with its group, the
     * open one's with null. A row that changes a setting stays and shows its new choice; one that happens on the drawing asks
     * [leave] to put the chat away first. The destructive row stays last.
     */
    private fun menuCard(open: cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group?, show: (cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group?) -> Unit, leave: (() -> Unit) -> Unit): View {
        val anchor: View = joybotBtn
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val again = { show(open) }
        /** A row whose work is on the drawing. */
        fun goRow(text: String, label: String, dot: Int? = null, icon: Int? = null, action: () -> Unit) = menuRow(text, label, dot, icon) { leave(action) }
        fun heading(title: String) = menuHeading(box, title)
        val wetSheet = prefs.getBoolean(PREF_WET_SHEET, DEFAULT_WET_SHEET)
        box.addView(cc.joycreator.joybrush.android.chrome.MenuTilesView(kit, open, lockedSketch) { g -> show(if (g == open) null else g) },
            LinearLayout.LayoutParams(MATCH, WRAP))
        // Whichever group is open: a grown-up looking for the way out of Kids looks here.
        if (fingerModes.inKids) box.addView(menuRow("Kids is on: hold here to leave", KIDS_HINT) {}.also { row ->
            holdToLeave(row) { leave { fingerModes.switchTo(cc.joycreator.joybrush.core.input.FingerModes.DRAW) } } })
        if (!lockedSketch && workingFile()?.let { cc.joycreator.joybrush.android.library.EarlierVersions.any(it) } == true) {
            box.addView(goRow("Earlier versions…", "Go back to how this drawing looked earlier; what is on the page now is kept too") { earlierVersions(anchor) })
        }
        if (open == null) return box
        heading(open.title)
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.BRUSH) {
            // Every brush's advanced settings (also: hold the brush in the drawer).
            val inHand = tools.current?.brushId?.let { id -> brushes.firstOrNull { it.id == id } }
            if (inHand != null) {
                box.addView(goRow("${inHand.name} settings…", "Adjust how this brush behaves, with a live preview; you can keep drawing while it is open",
                    icon = com.fadcam.studiokit.R.drawable.ic_brush_settings) {  // ICON-a: the crossed brush and wrench
                    openSettings(inHand)
                })
            }

            val linesOn = canvas.editableLines
            val linesBrushId = canvas.preset?.id
            if (BrushLinePreferences.canSwitch(canvas.preset)) box.addView(menuRow(if (linesOn) "Brush makes lines  ✓" else "Brush makes lines",
                if (linesOn) "Eligible strokes from this brush stay editable with Select. Tap to use pixels"
                else "This brush uses pixels. Tap to keep eligible strokes as editable lines") {
                if (canvas.preset?.id == linesBrushId) setEditableLines(!linesOn)
                again()
            })
        }
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.PEN) {
            addFingerModeRows(box, leave)
            // W1-P032: off until switched on. Needs no permission; it only lets the phone's notes button find JoyBrush.
            if (!lockedSketch) {
                val sketchOn = cc.joycreator.joybrush.android.quicksketch.QuickSketchSwitch.isOn(this)
                val sketchRow = cc.joycreator.joybrush.android.quicksketch.QuickSketchPolicy
                val sdk = android.os.Build.VERSION.SDK_INT
                box.addView(menuRow(sketchRow.rowTitle(sdk) + if (sketchOn) "  ✓" else "", sketchRow.rowAbout(sdk, sketchOn)) {
                    cc.joycreator.joybrush.android.quicksketch.QuickSketchSwitch.set(this, !sketchOn)
                    again()
                })
            }
            unibrush?.let { controller ->
                box.addView(goRow("Stabilizer…", "Choose each brush's suggestion or your own canvas stabilizer") {
                    controller.openStabilizer()
                })
            }
            // Smoothing lives here now: set once, rarely touched.
            val smoothHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val smoothValue = drawerText("${Math.round(canvas.smoothing * 100)}%", 12f).apply { typeface = cc.joycreator.joybrush.android.chrome.JbType.mono(context) }
            smoothHead.addView(drawerText("Smoothing", 14f), LinearLayout.LayoutParams(0, WRAP, 1f))
            smoothHead.addView(smoothValue, LinearLayout.LayoutParams(WRAP, WRAP))
            box.addView(smoothHead, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(10), dp(8), dp(10), 0) })
            box.addView(SeekBar(this).apply {
                tintSlider(this)
                max = 100
                progress = Math.round(canvas.smoothing * 100)
                kit.label(this, "Stroke smoothing")
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        canvas.smoothing = progress / 100f
                        // JB-1.05b: only a real move of the slider takes smoothing away from the brush file.
                        canvas.smoothingFromUser = true
                        smoothValue.text = "$progress%"
                    }

                    override fun onStartTrackingTouch(bar: SeekBar) {
                        // nothing to do
                    }

                    override fun onStopTrackingTouch(bar: SeekBar) {
                        // nothing to do
                    }
                })
            }, LinearLayout.LayoutParams(MATCH, dp(40)))

            // W1-P030/P031: what the pen's buttons do. Tap a row to go to its next choice; "Off" turns it off.
            menuHeading(box, "Pen buttons")
            box.addView(drawerText("Hold the side button down while you draw to select or nudge. Presses work while the pen hovers; " +
                "the remote button needs the S Pen's Bluetooth remote.", 11f).apply { setTextColor(kit.p.drawerDim) },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(10), dp(2), dp(10), dp(4)) })
            for (slot in cc.joycreator.joybrush.core.input.PenSlot.entries) {
                val now = penTricksNow().of(slot)
                box.addView(menuRow("${slot.label}: ${now.label}", "Tap to change what ${slot.label.lowercase()} does") {
                    val next = penTricksNow().cycled(slot)
                    fingerModes.change { it.copy(penButtons = next.encode()) }
                    again()
                })
            }
        }
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.TILT) addTiltRows(box, leave)
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.PAINT) {
            // The wash's two tastes (2026-11-11), wet sheet only: how even it is laid and how much paper grain shows in it.
            if (wetSheet) {
                if (canvas.washIsWet) box.addView(goRow("Dry the wash now",
                    "Wet watercolour dries where it lies, like a hair dryer. Left alone it dries by itself in a few minutes") {
                    popovers.close(); canvas.dryWashNow()
                })
                val wave = prefs.getString(PREF_WASH_WAVE, "little") ?: "little"
                box.addView(menuRow("Wash: ${mapOf("even" to "Even", "little" to "A little wavy", "wavy" to "Wavy")[wave] ?: "A little wavy"}",
                    "How evenly a quick watercolour stroke wets the paper: perfectly even, or with the faint scallops of a hand-laid wash. Tap to change") {
                    prefs.edit().putString(PREF_WASH_WAVE, when (wave) { "even" -> "little"; "little" -> "wavy"; else -> "even" }).apply()
                    applyWashTaste()
                    again()
                })
                val lift = prefs.getString(PREF_WASH_LIFT, "little") ?: "little"
                box.addView(menuRow("Wash lifts: ${mapOf("hardly" to "Hardly", "little" to "A little", "more" to "More", "full" to "Fully (as before)")[lift] ?: "A little"}",
                    "How much paint a wet brush takes back when it goes over a wash that is still wet. Tap to change; the next stroke takes it") {
                    prefs.edit().putString(PREF_WASH_LIFT, when (lift) { "hardly" -> "little"; "little" -> "more"; "more" -> "full"; else -> "hardly" }).apply()
                    applyWashTaste()
                    again()
                })
                val grain = prefs.getString(PREF_WASH_GRAIN, "half") ?: "half"
                box.addView(menuRow("Paper grain in washes: ${mapOf("none" to "None", "half" to "Half", "full" to "Full")[grain] ?: "Half"}",
                    "How strongly the paper's fine tooth shows in watercolour painted while zoomed out. Tap to change") {
                    prefs.edit().putString(PREF_WASH_GRAIN, when (grain) { "none" -> "half"; "half" -> "full"; else -> "none" }).apply()
                    applyWashTaste()
                    again()
                })
            }
            // Paper fibres (2026-11-17), wet sheet only: watercolour is drawn into thirsty paper along its fibres. Off = as before.
            if (wetSheet) {
                val fibres = prefs.getString(PREF_PAPER_FIBRES, "off") ?: "off"
                box.addView(menuRow("Paper fibres: ${mapOf("off" to "Off", "on" to "On", "strong" to "Strong")[fibres] ?: "Off"}",
                    "Wet watercolour creeps into thirsty paper along its fibres and pores: feathered edges on rice paper, crisp ones on sized watercolour paper. Tap to change; the next wash on dry paper takes it") {
                    prefs.edit().putString(PREF_PAPER_FIBRES, when (fibres) { "off" -> "on"; "on" -> "strong"; else -> "off" }).apply()
                    applyWashTaste()
                    again()
                })
            }
            // Water detail (2026-11-10): full-resolution water, or water on 2 x 2 pixel cells that runs about four times as fast.
            val fastWater = prefs.getBoolean(PREF_FAST_WATER, false)
            box.addView(menuRow(if (fastWater) "Water detail: Fast" else "Water detail: Detailed",
                if (fastWater) "Water runs and drips about four times as fast; the paper's fine grain beads a little less. Tap for detailed water"
                else "Water beads in the paper's finest grain, and runs slowly on big washes. Tap for fast water") {
                prefs.edit().putBoolean(PREF_FAST_WATER, !fastWater).apply()
                canvas.setMediaFastWater(!fastWater)
                again()
            })
            // Water speed (ledger C7): how fast running water may travel; above Normal the sheet takes more steps a frame.
            val waterSpeed = prefs.getFloat(PREF_WATER_SPEED, 1f).toDouble()
            box.addView(menuRow("Water speed: " + cc.joycreator.joybrush.core.media.WetSheetMath.speedWords(waterSpeed),
                "How fast running water travels on wet paper: slow, normal, quick or fast. Quick and fast need more from the phone. Tap for the next speed") {
                val next = cc.joycreator.joybrush.core.media.WetSheetMath.nextSpeed(waterSpeed)
                prefs.edit().putFloat(PREF_WATER_SPEED, next.toFloat()).apply()
                cc.joycreator.joybrush.androidkit.gl.media.WetSheet.flowSpeed = next
                again()
            })
            // Paint detail (MED-b 2026-12-18, a trial): realistic paint's working planes in 16-bit floats, faster for big oil and knives.
            val fastPaint = prefs.getBoolean(PREF_FAST_PAINT, false)
            box.addView(menuRow(if (fastPaint) "Paint detail: Fast (trial)" else "Paint detail: Full",
                if (fastPaint) "Big oil brushes and knives paint about a quarter faster; very thin glazes may mix a touch differently. Tap for full detail"
                else "Oil and knives mix in full detail. Tap to try fast paint: big brushes about a quarter faster") {
                prefs.edit().putBoolean(PREF_FAST_PAINT, !fastPaint).apply()
                canvas.setMediaFastPaint(!fastPaint)
                again()
            })
            // Running water (ATL-e step 1 2026-12-19, a trial): a tilted wash's bead slope read in one tap, about a tenth faster.
            val quickTilt = prefs.getBoolean(PREF_QUICK_TILT, false)
            box.addView(menuRow(if (quickTilt) "Running water: Quick (trial)" else "Running water: Full",
                if (quickTilt) "Washes on a tilted page run about a tenth faster; drips may fall a little differently. From the next wash. Tap for full"
                else "Drips on a tilted page in full. Tap to try quick running water: about a tenth faster, from the next wash") {
                prefs.edit().putBoolean(PREF_QUICK_TILT, !quickTilt).apply()
                canvas.setMediaQuickTilt(!quickTilt)
                again()
            })
            // Running water detail (W1-MEDa 2026-12-22, a trial; owner 12-16: parked, wants to see it live): drips on 2 x 2 cells.
            val coarseRun = prefs.getBoolean(PREF_COARSE_RUN, false)
            box.addView(menuRow(if (coarseRun) "Drip detail: Coarse while running (trial)" else "Drip detail: Full",
                if (coarseRun) "While a wash runs down a tilted page its water moves on cells twice as big, so drips keep up; full detail comes back when it settles or you paint. Drip edges are softer. Tap for full"
                else "Drips run in full detail. Tap to try coarser running water: faster drips with softer edges, full detail again once they settle") {
                prefs.edit().putBoolean(PREF_COARSE_RUN, !coarseRun).apply()
                canvas.setMediaCoarseRun(!coarseRun)
                again()
            })
        }
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.FILES && !lockedSketch) {
            box.addView(goRow("Share a picture…", "Send this drawing as a picture to another app: a message, an email, your photos") { startSharePicture() })
            box.addView(goRow("Save a copy…", "Save a copy of this drawing where you choose") { askWhereToSave() })
            box.addView(goRow("Open…", "Bring a drawing in from your files as a new drawing; this one stays as it is") { askWhichToOpen() })
            box.addView(goRow("Recent drawings…", "All your drawings, the newest first; this one is kept as it is") {
                popovers.close(); startActivity(Intent(this, cc.joycreator.joybrush.android.library.DrawingsActivity::class.java))
            })
            // FLD-f step 1: what was drawn over other apps with the floating recorder.
            if (cc.joycreator.joybrush.android.library.ScreenDrawings.installed()) {
                box.addView(goRow("Open a screen drawing…", "A copy of something you drew over another app with the floating recorder, with its layers and pages. The screen drawing stays as it is") { screenDrawings(anchor) })
            }
            // EVD-a / EVD-b / EVD-e / EVD-d: pictures in, and a new drawing at a chosen size or a photo's.
            box.addView(goRow("Bring in pictures…", "Pictures from your phone onto this drawing, each on a layer of its own; pick several at once") { askForPictures() })
            box.addView(goRow("Paste a picture", "A picture you copied in another app, onto a new layer") { pastePictureFromClipboard() })
            box.addView(goRow("Crop or resize the page…", "Drag the page's edges, or type its size; what is cut stays with the drawing, hidden") { cropPage() })
            // EVD-q: a plain New is the screen's size at once; the sizes are one row away.
            box.addView(goRow("New drawing", "Start a new drawing the size of this screen; this one is kept as it is") {
                popovers.close(); startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.intent(this))
            })
            box.addView(goRow("New at size…", "Start a new drawing at a size you pick: a photo's size, a square post, a video frame or A4") {
                popovers.close(); startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.atSize(this))
            })
            box.addView(goRow("Export…", "Export this board or the whole drawing, as a flat picture or a layered file") { exportMenu(anchor) })
            box.addView(goRow("Time-lapse", "Look back at how this drawing came about, from the first mark to now, and save it as a short video") {
                lapse?.open(boardOverlay.parent.parent as android.view.ViewGroup)
            })
            // EVD-i: a lecture: the screen records with the person's voice while they draw; the pill under the top bar stops it.
            if (JbScreenRecorder.installed()) {
                if (JbScreenRecorder.state(this) == JbScreenRecorder.IDLE) {
                    box.addView(goRow("Record the screen…", "Record a video of the screen and your voice while you draw. Android asks you to allow it first; the red pill at the top stops it") { startScreenRecording() })
                } else {
                    box.addView(goRow("Stop recording", "Stop the screen recording; the video goes to your Library", dot = kit.p.stateDestroy) { JbScreenRecorder.stop(this) })
                }
            }
            // FILE-a (brief §0 3b): the Library picture is the last view unless the person pins one; one row, its words say
            // which way it goes now.
            workingFile()?.name?.let { file -> coverRow(box, file, leave) }
            // W1-P026: pin the parts and open the drawing in Avatar Studio (board/PuppetPinsOverlay, handoff/AvatarExport).
            box.addView(goRow(getString(cc.joycreator.joybrush.android.R.string.jb_puppet_menu_row), getString(cc.joycreator.joybrush.android.R.string.jb_puppet_menu_label)) {
                cc.joycreator.joybrush.android.board.PuppetPinsOverlay.open(this, kit, boardOverlay.parent.parent as android.view.ViewGroup, canvas, workingFile(), joybotEnv.drawingName() ?: canvas.boardDocument?.name ?: "New character", overlaysView)
            })

        }
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.LAYERS) {
            // W1-P037: the Text tool from Joybot's panel too (the same pop-up as the strip's Text button: one chooser,
            // looks picked by their moving pictures).
            if (cc.joycreator.joybrush.android.text.JbTextLooks.installed()) {
                box.addView(goRow("Words…", "Type words and pick a TitleScreen look by its picture; they land as paint you can move") {
                    openText()
                })
            }
            val flattenPref = prefs.getString(PREF_FLATTEN_HIDDEN, "ask") ?: "ask"
            box.addView(menuRow("Hidden layers on Flatten: ${mapOf("ask" to "Ask", "keep" to "Keep", "discard" to "Discard")[flattenPref]}",
                "What Flatten does with hidden layers. Tap to change: Ask, Keep, Discard") {
                val next = when (flattenPref) { "ask" -> "keep"; "keep" -> "discard"; else -> "ask" }
                prefs.edit().putString(PREF_FLATTEN_HIDDEN, next).apply()
                again()
            })
            // The one destructive row carries the one colour allowed to mean "something is lost", as a dot: red TEXT over a
            // see-through panel was hard to read on the Note 9. Undo brings the drawing back.
            box.addView(goRow("Clear drawing", "Empty every layer. Undo brings it all back", dot = kit.p.stateDestroy) { endSelection(); canvas.clearDrawing() })
        }
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.SCREEN) {
            // TAB-1 K11: only where the brush panels can stand open (a wide window).
            if (resources.configuration.screenWidthDp >= BRUSH_DOCK_FROM_DP) {
                val aside = prefs.getBoolean(PREF_PAPER_ASIDE, false)
                box.addView(menuRow("Paper beside panels: ${if (aside) "On" else "Off"}",
                    "On: the drawing steps aside for the standing brush panels instead of lying under them") {
                    prefs.edit().putBoolean(PREF_PAPER_ASIDE, !aside).apply()
                    fitPaperBesidePanels()
                    again()
                })
            }

            val keepsLapse = prefs.getBoolean(PREF_TIMELAPSE, true)
            box.addView(menuRow(if (keepsLapse) "☑  Keep a time-lapse" else "☐  Keep a time-lapse",
                "A small picture after each change while you paint, kept on this device only. See it under Files, Time-lapse") {
                prefs.edit().putBoolean(PREF_TIMELAPSE, !keepsLapse).apply()
                again()
            })
            box.addView(goRow("Put everything back", "Move the tool strip and the reference picture back to where they started") { putEverythingBack() })
        }
        if (open == cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group.LOOK) {
            // The Look settings (UI-JBRAND): the calls the owner makes on the phone, one row each, default first, every one live.
            for (setting in cc.joycreator.joybrush.android.chrome.JbLook.Setting.values()) {
                box.addView(menuRow("${setting.title}: ${kit.look.get(setting).label}",
                    "${setting.title}. Tap for the next: ${setting.choices.joinToString(", ") { it.label }}") {
                    kit.look.next(setting)
                    strip.invalidateMarks()   // switching to Invisible: the strip's marks read the picture straight away
                    checkIcons()
                    again()
                })
            }
            // Kept to compare the old engines with the new ones; not for every day.
            box.addView(menuRow(if (moreAdvancedOpen) "Advanced  ⌄" else "Advanced  ›",
                if (moreAdvancedOpen) "Hide the switches kept to compare old and new engines" else "Show the switches kept to compare old and new engines") {
                moreAdvancedOpen = !moreAdvancedOpen
                again()
            })
            if (moreAdvancedOpen) {
                val outer = box
                val advanced = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                run {
                    @Suppress("NAME_SHADOWING") val box = advanced
                    // The paint engine (October 20): the atlas paints pencil, watercolour and oil on the whole layer, with no window edge;
                    // the window is the old engine, kept so the two can be compared on the same drawing.
                    val atlasOn = prefs.getString(PREF_PAINT_ENGINE, DEFAULT_PAINT_ENGINE) == "atlas"
                    box.addView(menuRow(if (atlasOn) "Paint engine: Atlas (new)" else "Paint engine: Window (old)",
                        if (atlasOn) "Pencil, watercolour and oil work on the whole layer: no edge where the water stops. Tap for the old window"
                        else "Pencil, watercolour and oil work in a patch near the pen (water stops at its edge). Tap for the new atlas") {
                        prefs.edit().putString(PREF_PAINT_ENGINE, if (atlasOn) "window" else "atlas").apply()
                        canvas.setMediaAtlas(!atlasOn)
                        again()
                    })
                    // Watercolour's engine (2026-11-10): the wet sheet, or the layer's own squares as before, kept to compare.
                    box.addView(menuRow(if (wetSheet) "Watercolour: Wet sheet (new)" else "Watercolour: In the layer (old)",
                        if (wetSheet) "Wet watercolour floats on one sheet over the paper and sets into it as it dries: no squares, and it keeps the clock's pace. Tap for the old way"
                        else "Wet watercolour lives in the layer's squares, as before. Tap for the new wet sheet") {
                        prefs.edit().putBoolean(PREF_WET_SHEET, !wetSheet).apply()
                        canvas.setWetSheet(!wetSheet)
                        again()
                    })
                    // The owner's watercolour comparison (October 18): steps through the ways the water trades work for speed.
                    val water = WaterTest.of(prefs.getString(PREF_WATER_TEST, null))
                    box.addView(menuRow("Water test: ${water.label}", "${water.about} Tap for the next one") {
                        val next = WaterTest.next(water.id)
                        prefs.edit().putString(PREF_WATER_TEST, next.id).apply()
                        canvas.mediaWaterAB = next.ab
                        again()
                    })
                }
                outer.addView(advanced, LinearLayout.LayoutParams(MATCH, WRAP).apply { marginStart = dp(8) })
            }
        }
        return box
    }

    /** Test: a sheet of test strokes on the drawing with the brush in hand, above the sheet that covers the lower screen. */
    private fun drawTestSheet() {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()
        val left = w * 0.05f
        val top = h * 0.06f
        val strokes = TuftTestSheet.strokes(w * 0.9f, h * 0.36f)
            .map { s -> s.map { it.copy(x = it.x + left, y = it.y + top) } }
        canvas.drawStrokes(strokes)
    }

    /**
     * The test-stroke stage every brush editor shares (BRUSH-UI §L, 11-27): a second live canvas on the drawing's paper,
     * with the captions under it, redrawn with the sample sheet and whatever the owner drew there each time [redrawSoon]
     * is called. [shown] is the brush as the editor has it now. Every brush uses it, picture-tip brushes included: the
     * stage reads their pictures through the drawing's own lookup.
     */
    inner class BrushStage(private val shown: () -> BrushPreset) {
        val preview = JbCanvasView(this@JoyBrushActivity).apply {
            // Above the drawing's own surface, below the chrome.
            setZOrderMediaOverlay(true)
            longPressEyedropper = false
            paperArgb = canvas.paperArgb
            colorArgb = canvas.strokeColor
            // What the owner draws here is laid again with every slider move (2026-10-27).
            keepDrawnStrokes = true
            // Watercolour on a small wet sheet of its own, pencil and oil in a 4 x 3 atlas: a second canvas, let go on close.
            smallMediaPreview = true
            // A stroke the preview could not lay is not said over the sheet, but it is written down (never silent).
            onRefused = { why -> android.util.Log.w("JoyBrushSheet", "settings preview refused a stroke: $why") }
        }
        // The sheet's groups named under them (pressure, tilt, speed, turn): views over the preview's surface.
        val framed = FrameLayout(this@JoyBrushActivity).apply {
            // Under the surface, the drawing's paper with the same round corners: until the surface's first frame (or where
            // it never draws, as on the emulator's software GPU) the stage is paper, never the drawer's grey with the caps
            // doubling it into dark corner marks. Once the surface draws, it covers this.
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(canvas.paperArgb or 0xFF000000.toInt())
                cornerRadius = kit.dp(cc.joycreator.joybrush.android.chrome.UnibrushHostController.STAGE_CORNER_DP)
            }
            addView(preview, FrameLayout.LayoutParams(MATCH, MATCH))
            for (c in BrushPreviewStrokes.captions) addView(drawerText(c.text, 10f).apply {
                // On the preview's paper, not the drawer: dark on light paper, light on dark.
                alpha = 0.55f
                setTextColor(if (androidx.core.graphics.ColorUtils.calculateLuminance(canvas.paperArgb) > 0.5) 0xFF000000.toInt() else -1)
                setShadowLayer(3f, 0f, 0f, canvas.paperArgb)
            }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
            addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ ->
                val g = v as FrameLayout
                for ((i, c) in BrushPreviewStrokes.captions.withIndex()) {
                    val t = g.getChildAt(i + 1)
                    t.translationX = (r - l) * c.centreX - t.width / 2f
                }
            }
            // Slightly round corners (BRUSH-UI §L addition 5): caps over the live surface, which Android 10 cannot clip.
            addView(cc.joycreator.joybrush.android.chrome.StageCorners(this@JoyBrushActivity,
                kit.dp(cc.joycreator.joybrush.android.chrome.UnibrushHostController.STAGE_CORNER_DP),
                com.fadcam.ui.faditor.tools.DrawerFill.fill(this@JoyBrushActivity)), FrameLayout.LayoutParams(MATCH, MATCH))
        }
        val view: View get() = framed
        val canvasView: JbCanvasView get() = preview
        val redraw = Runnable {
            if (preview.width > 0 && preview.height > 0) {
                val shownBrush = shown()
                // What lies under the test stroke, where this brush samples (owner, 11-16): plain paper for a brush that
                // picks nothing up, a fine grey checkerboard for a smudge or an eraser, a blob of a second colour of the same
                // paint for one that carries colour, laid by that paint's own brush (never this one: TestStroke.lineBrushId).
                // Then the swatch, the lines and his curve with this brush, then everything the owner drew here.
                val ts = cc.joycreator.joybrush.core.brush.TestStroke
                val underpaint = ts.underpaintFor(shownBrush)
                val sheet = BrushPreviewStrokes.sheet(preview.width.toFloat(), preview.height.toFloat(), underpaint = underpaint)
                val (under, rest) = sheet.partition { it.under }
                val underBrush = brushes.firstOrNull { it.id == ts.lineBrushId(shownBrush) }
                val second = secondColour(canvas.strokeColor)
                val checker = underpaint == cc.joycreator.joybrush.core.brush.TestStroke.Underpaint.CHECKER
                if (under.isNotEmpty() && underBrush != null && preview.surfaceReady) {
                    preview.preset = cc.joycreator.joybrush.core.chrome.ToolMemory.sized(underBrush,
                        ts.blobBrushPx(preview.width, preview.height, 12f), 1f)
                    preview.replaceWithStrokes(under.map { it.samples }, under.map { second })
                    preview.preset = shownBrush
                    preview.drawStrokes(rest.map { it.samples } + preview.drawnStrokes, rest.map { if (it.second) second else null })
                } else {
                    preview.preset = shownBrush
                    preview.replaceWithStrokes(rest.map { it.samples } + preview.drawnStrokes,
                        rest.map { it.argb ?: if (it.second) second else null }, checker = checker)
                }
            }
        }
        fun redrawSoon() {
            preview.removeCallbacks(redraw)
            preview.postDelayed(redraw, PREVIEW_DEBOUNCE_MS)
        }
        /** Wipe what the owner drew here; the sample strokes stay. */
        fun clear() { preview.drawnStrokes.clear(); redrawSoon() }
        init {
            preview.onReady = { redrawSoon() }
            // A brush with picture tips (an imported brush, a Unibrush image mode) finds its pictures where the drawing
            // does: the stage asks the drawing's own lookup at each stroke, so its tips are the ones the pen will lay.
            preview.brushPngs = { p -> canvas.brushPngs?.invoke(p) }
        }
    }

    /**
     * A brush's advanced settings (owner, 2026-09-30): a live preview, then every slider the brush has. The sheet does not
     * catch the canvas. Each move re-applies the brush (the NEXT stroke uses it) and redraws the preview; the positions are
     * saved when a finger lifts off a slider. [brush] is the brush as it SHIPS; its saved positions are laid over it here.
     */
    private fun openSettings(brush: BrushPreset) {
        if (unibrush?.isFamily(brush) == true) {
            chooseDrawerBrush(brush, settings = true)
            return
        }
        fun previewBrush(): BrushPreset {
            val tuned = BrushTuning.apply(brush, tuning)
            // At the size the tool in hand has for it, so the preview is the stroke the pen will make.
            val size = tools.current?.takeIf { it.brushId == brush.id }?.sizePx ?: tuned.size.base
            return cc.joycreator.joybrush.core.chrome.ToolMemory.sized(tuned, size, tuned.opacity.base)
        }
        val stage = BrushStage { previewBrush() }
        val preview = stage.canvasView
        val framed = stage.view
        fun redrawSoon() = stage.redrawSoon()
        fun save() = prefs.edit().putString(PREF_TUNING, BrushTuning.encode(tuning)).apply()
        val view = BrushSettingsView(kit, brush, tuning[brush.id] ?: emptyMap(), framed,
            onChange = { positions, done ->
                tuning = tuning + (brush.id to positions)
                applyTool()
                redrawSoon()
                if (done) save()
            },
            onReset = {
                tuning = tuning - brush.id
                applyTool()
                redrawSoon()
                save()
            },
            onTest = { drawTestSheet() },
            onDone = { if (settingsDock != null) closeSettingsDock() else popovers.close() },
            onClear = { preview.drawnStrokes.clear(); redrawSoon() },
            editableLines = if (BrushLinePreferences.canSwitch(brush)) BrushLinePreferences(prefs).enabled(brush) else null,
            onEditableLinesChanged = { on ->
                if (canvas.preset?.id == brush.id) setEditableLines(on)
            },
            // BRUSH-UI section K.3: the slider ends, the test stroke's S-turns with no stripes, from the shared cache.
            endPicture = { p, w, h, part, dabScale, onReady ->
                val ask = brushPreviews.request(cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest.snapshot(p, w, h,
                    cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle(ink = kit.p.drawerInk),
                    part = part, stripes = false, dabScalePx = dabScale), onReady)
                ({ ask.cancel() })
            },
            mediaChoices = cc.joycreator.joybrush.android.chrome.MediaChoices.forBrush(brush),
            brushPicture = { path -> canvas.brushPngs?.invoke(brush)?.png(path) },
        )
        // The pen dot and the curves' markers follow the pen on the drawing and on the preview alike.
        val reading: (Float, Float, Float) -> Unit = { p, t, o -> view.showReading(p, t, o) }
        preview.onPenReading = reading
        // TAB-1 K10: with the brush panel standing open on a wide window, the settings stand beside it and stay
        // open while you paint, until their own close. The drawing's pen reading is set after the surface is shown:
        // showing it closes the one before, whose close clears the reading.
        if (brushDock != null) dockBrushSettings(view) { canvas.onPenReading = null }
        else popovers.showSheet(view, maxWidthDp = 600f, alignEnd = placement.edge == StripPlacement.Edge.RIGHT,
            onClosed = { canvas.onPenReading = null }, modal = false)
        canvas.onPenReading = reading
    }

    /** TAB-1 K10: the brush settings standing beside the brush panel; null while closed. */
    private var settingsDock: FrameLayout? = null
    /** What closing the standing settings must also do (the opener's own clean-up). */
    private var settingsDockClosed: (() -> Unit)? = null

    private fun closeSettingsDock() {
        val dock = settingsDock
        if (dock != null) {
            (dock.parent as? android.view.ViewGroup)?.removeView(dock)
            settingsDock = null
            val closed = settingsDockClosed
            settingsDockClosed = null
            closed?.invoke()
        }
        fitPaperBesidePanels()
        backWatch.sync()
    }

    /** TAB-1 K11: how far the drawing is slid aside for the standing panels, screen px (0 = not slid). */
    private var paperAsideShiftPx = 0f

    /**
     * TAB-1 K11 (owner: "that should just be an option in settings"): with "Paper beside panels" on, the drawing
     * slides aside by the standing brush panels' width, so what lay under them shows beside them; it slides back
     * when they close. A pan of the drawing's own view, so the paper still fills the screen and everything drawn in
     * the drawing's coordinates (guides, symmetry, reference, Select, boards) moves with it; your own pans and zooms
     * meanwhile are kept. Off (the default): the drawing stays under the panels, exactly as before.
     */
    private fun fitPaperBesidePanels() {
        if (!::canvas.isInitialized || !::prefs.isInitialized) return
        val on = prefs.getBoolean(PREF_PAPER_ASIDE, false)
        val inset = when {
            !on -> 0
            settingsDock != null -> dp(BRUSH_DOCK_RAIL_GAP + BRUSH_DOCK_DP + 8 + BRUSH_SETTINGS_DOCK_DP)
            brushDock != null -> dp(BRUSH_DOCK_RAIL_GAP + BRUSH_DOCK_DP)
            else -> 0
        }
        val want = (if (placement.edge == StripPlacement.Edge.RIGHT) -inset else inset).toFloat()
        val delta = want - paperAsideShiftPx
        if (delta == 0f) return
        paperAsideShiftPx = want
        canvas.view.panX += delta
        canvas.requestRender()
        canvas.onViewMoved?.invoke()
    }

    /**
     * The settings view (classic or Unibrush) in a tall panel beside the brush panel, on the same side of the screen.
     * The view's own Done / x close it ([closeSettingsDock]); [onClosed] is the opener's clean-up.
     */
    private fun dockBrushSettings(view: View, onClosed: () -> Unit) {
        val host = topBar.parent as? FrameLayout ?: return
        closeSettingsDock()
        popovers.close()
        val dock = FrameLayout(this).apply {
            val r = dp(14).toFloat()
            kit.surface(this, floatArrayOf(r, r, r, r, r, r, r, r))
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        dock.addView(android.widget.ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(view) },
            FrameLayout.LayoutParams(MATCH, MATCH))
        val right = placement.edge == StripPlacement.Edge.RIGHT
        host.addView(dock, FrameLayout.LayoutParams(dp(BRUSH_SETTINGS_DOCK_DP), MATCH,
            Gravity.TOP or (if (right) Gravity.END else Gravity.START)).apply {
            topMargin = topBar.height.coerceAtLeast(dp(44))
            bottomMargin = dp(12)
            // Beside the brush panel, which stands beside the rail.
            val inset = dp(BRUSH_DOCK_RAIL_GAP + BRUSH_DOCK_DP + 8)
            if (right) marginEnd = inset else marginStart = inset
        })
        settingsDock = dock
        settingsDockClosed = onClosed
        fitPaperBesidePanels()
        backWatch.sync()
    }

    /** The preview's crossing stroke: the colour in hand turned well round the wheel, so it reads against it (and dark on light). */
    private fun secondColour(argb: Int): Int {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, hsv)
        hsv[0] = (hsv[0] + 150f) % 360f
        hsv[1] = maxOf(hsv[1], 0.55f)
        hsv[2] = if (hsv[2] > 0.6f) 0.45f else 0.85f
        return android.graphics.Color.HSVToColor(hsv)
    }

    private fun menuRow(text: String, label: String, dot: Int? = null, icon: Int? = null, on: Boolean = false,
                        action: () -> Unit): View =
        drawerText(text, 14f).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (icon != null) {
                // ICON-1: zinc when off; on = a solid cyan tile with the icon punched out in the ground colour.
                val glyph = androidx.core.content.ContextCompat.getDrawable(context, icon)!!.mutate()
                glyph.setTint(if (on) kit.p.ground else kit.p.drawerDim)
                val size = dp(28); val inset = dp(4)
                val d = if (on) android.graphics.drawable.LayerDrawable(arrayOf(GradientDrawable().apply {
                    setColor(kit.p.stateSelected); cornerRadius = dp(6).toFloat()
                }, glyph)).apply { setLayerInset(1, inset, inset, inset, inset) } else
                    android.graphics.drawable.InsetDrawable(glyph, inset)
                d.setBounds(0, 0, size, size)
                setCompoundDrawablesRelative(d, null, null, null)
                compoundDrawablePadding = dp(10)
            } else if (dot != null) {
                val d = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(dot)
                    setSize(dp(7), dp(7))
                }
                setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null)
                compoundDrawablePadding = dp(8)
            }
            setPadding(dp(10), 0, dp(10), 0)
            minHeight = dp(40)
            kit.label(this, if (icon != null && on) "$label (on)" else label)
            background = pressWash()
            setOnClickListener {
                popovers.close()
                action()
            }
        }

    private fun drawerText(text: String, sp: Float): TextView = TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(kit.p.drawerInk)
        kit.words(this)
    }

    /** Sliders in the chrome: a drawer-ink thumb on a faint track, as the mockup drew them — never the platform's accent. */
    private fun tintSlider(s: SeekBar) {
        val ink = android.content.res.ColorStateList.valueOf(kit.p.drawerInk)
        s.thumbTintList = ink
        s.progressTintList = ink
        s.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(kit.ink(0.25f))
    }

    /** A pressed row washes with drawer ink at 20%; idle rows are bare. */
    private fun pressWash(): android.graphics.drawable.Drawable = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply {
            cornerRadius = kit.dp(10f)
            setColor(kit.ink(0.2f))
        })
    }

    // ── paper tilt (M5.6, owner 2026-10-11): wet paint runs downhill when the paper is tipped ──

    private fun buildTilt(overlays: FrameLayout) {
        paperTilt = PaperTiltController(this, canvas)
        // UI-JBRAND (owner, 12-04): the pad starts in Phone mode, or Manual on a phone that cannot feel tilt.
        tiltPad = TiltPadView(kit, hasSensor = paperTilt.phoneTiltAvailable,
            startPhone = prefs.getString(PREF_TILT_PAD_MODE, "phone") == "phone").apply {
            onPad = { paperTilt.padMoved(it) }
            onModeChanged = { phone ->
                prefs.edit().putString(PREF_TILT_PAD_MODE, if (phone) "phone" else "manual").apply()
                applyTiltMode()
            }
            water.liveSource = { canvas.mediaLiveWater }
            water.restingSource = { canvas.mediaRestingWater }
            water.onRefill = { canvas.mediaRefillWater() }
            water.onStep = { step -> setWaterStep(step) }
        }
        paperTilt.onPhoneScreen = { tiltPad.phoneMoved(it) }
        overlays.addView(tiltPad, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END))
        tiltPad.setWanted(prefs.getBoolean(PREF_TILT_PAD, false))
        paperTilt.flatIsLevel = prefs.getString(PREF_TILT_LEVEL, "flat") != "hold"
        applyTiltMode()
        applyMediaChoices()
        showWaterGauge()
    }

    /**
     * Whether the phone's tilt is listened to. With the pad shown, its mode decides (Phone listens, Manual does not);
     * with the pad hidden, the ⋯ menu's "Tilt with phone" does, as before. While it listens the screen does not turn.
     */
    private fun applyTiltMode() {
        val padShown = prefs.getBoolean(PREF_TILT_PAD, false)
        val phone = paperTilt.phoneTiltAvailable && (if (padShown) prefs.getString(PREF_TILT_PAD_MODE, "phone") == "phone"
            else prefs.getBoolean(PREF_TILT_PHONE, false))
        paperTilt.phoneTilt = phone
        if (padShown) tiltPad.showPhoneMode(phone)
        lockRotationForTilt(phone)
    }

    /** W1-P034/P035: the brush in hand's own media choices (kept in its tuning, not its file) reach the engine. */
    private fun applyMediaChoices() {
        val p = canvas.preset
        val mine = p?.id?.let { tuning[it] }
        canvas.mediaKeepsWater = cc.joycreator.joybrush.android.chrome.MediaChoices.keepsWater(p, mine)
        canvas.oilPicksUpUnderneath = cc.joycreator.joybrush.android.chrome.MediaChoices.oilPicksUp(p, mine)
        if (::tiltPad.isInitialized) tiltPad.water.keepsWater = canvas.mediaKeepsWater
    }

    /** The tilt pad shows while the brush in hand lays paint that runs, and its water gauge with a watercolour brush, at its Water step. */
    private fun showWaterGauge() {
        if (!::tiltPad.isInitialized) return
        val media = canvas.preset?.media?.takeIf { it.medium == cc.joycreator.joybrush.core.brush.MEDIUM_WET }
        tiltPad.setRuns(canvas.preset?.media?.runsDownhill == true)
        tiltPad.water.setBrush(media?.wetness)
        // A brush the tuning cannot reach (a Unibrush family member keeps its own settings) shows its water but is not scrubbed.
        tiltPad.water.isEnabled = media != null && brushes.any { it.id == canvas.preset?.id }
    }

    /** The gauge was scrubbed: the brush in hand takes the Water step, as if moved in its settings (kept with the tuning). */
    private fun setWaterStep(step: Int) {
        val id = canvas.preset?.id ?: return
        if (brushes.none { it.id == id }) return
        val last = cc.joycreator.joybrush.core.media.WETNESS.lastIndex
        tuning = tuning + (id to ((tuning[id] ?: emptyMap()) + ("media.wetness" to step / last.toFloat())))
        applyTool()
        prefs.edit().putString(PREF_TUNING, BrushTuning.encode(tuning)).apply()
    }

    /** The two switches, in the ⋯ menu beside the other things set once and rarely touched. */
    private fun addTiltRows(box: LinearLayout, leave: (() -> Unit) -> Unit) {
        val padOn = prefs.getBoolean(PREF_TILT_PAD, false)
        box.addView(menuRow(if (padOn) "Tilt pad  ✓" else "Tilt pad",
            "A small pad in the corner while you hold a brush whose paint runs (watercolour, or oil with thinner): drag its puck to tip the paper, double-tap to level it") { leave {
            prefs.edit().putBoolean(PREF_TILT_PAD, !padOn).apply()
            tiltPad.setWanted(!padOn)
            applyTiltMode()
            if (!padOn && canvas.preset?.media?.runsDownhill != true) toast("The tilt pad shows when you pick up a watercolour brush.")
        } })
        if (paperTilt.phoneTiltAvailable) {
            val phoneOn = paperTilt.phoneTilt
            // Off, then level = lying flat on a table, then level = the way it is held when switched on (the old way).
            val flat = paperTilt.flatIsLevel
            box.addView(menuRow(if (!phoneOn) "Tilt with phone: Off" else if (flat) "Tilt with phone: Flat is level" else "Tilt with phone: My hold is level",
                if (!phoneOn) "Tip the phone to tip the paper so wet paint runs downhill. Tap to turn on"
                else if (flat) "Lying flat on a table the paint stays put; tipped, it runs downhill. Tap to take the way you hold it as level instead"
                else "The way you held the phone when this was switched on counts as level. Tap to turn off") { leave {
                val on = !phoneOn || flat          // Off -> flat -> hold -> Off
                val nextFlat = !phoneOn
                prefs.edit().putBoolean(PREF_TILT_PHONE, on).putString(PREF_TILT_LEVEL, if (nextFlat) "flat" else "hold")
                    .putString(PREF_TILT_PAD_MODE, if (on) "phone" else "manual").apply()
                paperTilt.phoneTilt = false        // so switching on again takes the pose anew
                paperTilt.flatIsLevel = nextFlat
                applyTiltMode()
            } })
        }
    }

    /**
     * Tipping the phone to run the paint must never turn the screen (owner, 10-19): while "Tilt with phone" is on the
     * screen stays as it is, whatever the phone's own auto-rotate setting says.
     */
    private fun lockRotationForTilt(on: Boolean) {
        requestedOrientation = if (on) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    /** Owner decision 5: everything movable, and one way back. */
    private fun putEverythingBack() {
        placement = StripPlacement.DEFAULT
        strip.edge = placement.edge
        prefs.edit().putString(PREF_STRIP, placement.encode()).apply()
        strip.post { placeStrip() }
        reference.putBack()
    }

    /** Four fingers: the chrome fades out, or back in (170 ms). The drawing and the pinned reference are never touched. */
    private fun toggleChrome() {
        chromeShown = !chromeShown
        startLineAllowed()
        popovers.close()
        if (chromeShown) boardController?.resume() else boardController?.hide()
        val views = if (columnOpen) listOf<View>(topBar, strip, hairline, column, boardOverlay) else listOf<View>(topBar, strip, hairline, boardOverlay)
        tiltPad.setChromeShown(chromeShown)
        for (v in views) {
            v.animate().cancel()
            if (chromeShown) {
                v.visibility = View.VISIBLE
                v.animate().alpha(1f).setDuration(170L).start()
            } else {
                v.animate().alpha(0f).setDuration(170L).withEndAction { if (!chromeShown) v.visibility = View.GONE }.start()
            }
        }
    }

    // ── layers (JB-2.04): the column, its panel, the thumbnails ──

    private val columnHost = object : LayerColumnView.Host {
        override fun openPaper(anchor: View) = openPaperSheet()

        override fun addLayer() {
            canvas.addLayer()
        }

        override fun addPicture(anchor: View) = pictureMenu(anchor)

        override fun selectLayer(id: String) = canvas.selectLayer(id)
        override fun openLayer(id: String, anchor: View) = layerPanel(id, anchor)
        override fun moveLayer(id: String, toIndex: Int) = canvas.moveLayer(id, toIndex)

        /** TAB-1 K9: the buttons on a pulled-out row do what the layer's own panel does. */
        override fun layerAction(id: String, action: LayerColumnView.LayerAction) {
            val layer = canvas.layers[id] ?: return
            when (action) {
                LayerColumnView.LayerAction.TOGGLE_VISIBLE -> canvas.setLayerVisible(id, !layer.visible)
                LayerColumnView.LayerAction.TOGGLE_LOCK -> canvas.setLayerLocked(id, !layer.locked)
                LayerColumnView.LayerAction.DUPLICATE -> canvas.duplicateLayer(id)
                LayerColumnView.LayerAction.MERGE_DOWN -> canvas.mergeDown(id, boardController?.selectedBoardId)
                LayerColumnView.LayerAction.DELETE -> canvas.deleteLayer(id)
            }
        }

        override fun setLayerHeld(boardId: String, layerId: String, held: Boolean) {
            if(boardController?.selectedBoardId != boardId) return
            boardController?.stopPreview()
            canvas.editBoards { doc ->
                if(boardController?.selectedBoardId != boardId) throw cc.joycreator.joybrush.core.doc.DocException("select that Animation board again")
                cc.joycreator.joybrush.core.doc.RegionDocumentOps.setHeld(doc,boardId,layerId,held)
            }
        }

        /** JB-2.23 Decision 9: the brush goes to the mask only because the person tapped the mask. */
        override fun maskTapped(id: String) {
            if (canvas.activeLayerId != id) canvas.selectLayer(id)
            val on = !canvas.editingMask
            canvas.setEditingMask(on)
            if (on && canvas.editingMask) toast("Painting on the mask: dark hides, light shows")
        }
    }

    private val paperPicks by lazy { cc.joycreator.joybrush.android.library.PaperPicksHost(this) }

    private fun openPaperSheet() {
        popovers.close()
        val before = canvas.documentPaper
        lateinit var sheet: PaperSheetView
        sheet = PaperSheetView(kit, before, PaperResources.catalogue, object : PaperSheetView.Host {
            override fun apply(paper: Paper) {
                if (paperSheet !== sheet || destroyed) return
                canvas.applyDocumentPaper(paper)
                noteChange()
            }
            override fun pickColour(tint: Boolean, current: Int, onPicked: (Int?) -> Unit) {
                val start = canvas.documentPaper
                var committed = false
                paperPickerRevert = { canvas.applyDocumentPaper(start); noteChange() }
                ColorPickerDialog.show(this@JoyBrushActivity, if(tint) "Paper tint" else "Paper colour", current, false,
                    { live -> if (live != null && paperSheet === sheet && !destroyed) onPicked(live) },
                    { picked ->
                        if (paperSheet === sheet && !destroyed) {
                            committed = true
                            paperPickerRevert = null
                            onPicked(picked)
                        }
                    }, null, {
                        if (!committed && paperSheet === sheet && !destroyed) paperPickerRevert?.invoke()
                        paperPickerRevert = null
                    })
            }
            override fun close() { popovers.close() }
        }, paperPicks)
        paperSheet = sheet
        // Paper picks (owner, 12-05): read Supplies/Papers/Paper picks.json again each visit (he may have edited it).
        paperPicks.onChanged = { if (paperSheet === sheet && !destroyed) sheet.picksChanged() }
        paperPicks.reload()
        popovers.showSheet(sheet, maxWidthDp = PaperSheetView.MAX_WIDTH_DP,
            alignEnd = placement.edge == StripPlacement.Edge.RIGHT, modal = false, onClosed = {
                paperPickerRevert?.invoke()
                paperPickerRevert = null
                paperSheet = null
                paperPreviewRevision++
                canvas.commitPaperVisit(before)
                prefs.edit().putString(PREF_NEW_PAPER, Json.encodeToString(Paper.serializer(), canvas.documentPaper)).apply()
                refreshPaper(canvas.documentPaper)
            })
        refreshPaper(before)
    }

    /** One worker owns the bounded cache; obsolete slider/closed-sheet work never reaches views. */
    private fun refreshPaper(p: Paper) {
        if (destroyed || !::column.isInitialized) return
        selection?.paperChanged()
        val sheet = paperSheet
        sheet?.refresh(p)
        val requests = sheet?.previewRequests().orEmpty()
        val revision = ++paperPreviewRevision
        val resolved = PaperState.resolve(p, PaperResources.catalogue)
        paperPreviewWorker.execute {
            if (destroyed || revision != paperPreviewRevision) return@execute
            try {
                // Square, because LayerColumnView's paper swatch is a circle and PaperPreviews
                // documents "the UI clips a returned square to a circle". 64x32 stretched the
                // texture 2:1 inside the circle. Caught by the brush specialist.
                val swatch = paperBitmap(paperPreviews.crop(resolved, 64), 64, 64)
                ui.post {
                    if (!destroyed && revision == paperPreviewRevision) column.setPaperPreview(swatch)
                }
                for (request in requests) {
                    if (destroyed || revision != paperPreviewRevision) break
                    val bitmap = paperBitmap(paperPreviews.crop(request.paper,request.size),request.size,request.size)
                    ui.post {
                        if (!destroyed && revision == paperPreviewRevision && paperSheet === sheet)
                            sheet?.setPreview(request,bitmap)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("JoyBrushPaper", "Paper preview unavailable", e)
            }
        }
    }

    private fun paperBitmap(bytes: ByteArray, w: Int, h: Int): Bitmap {
        val argb = IntArray(w*h) { i ->
            val j=i*4
            ((bytes[j+3].toInt() and 255) shl 24) or ((bytes[j].toInt() and 255) shl 16) or
                ((bytes[j+1].toInt() and 255) shl 8) or (bytes[j+2].toInt() and 255)
        }
        return Bitmap.createBitmap(argb,w,h,Bitmap.Config.ARGB_8888)
    }

    private fun setColumnOpen(open: Boolean) {
        columnOpen = open
        column.visibility = if (open && chromeShown) View.VISIBLE else View.GONE
        layersBtn.on = open
        prefs.edit().putBoolean(PREF_LAYERS_OPEN, open).apply()
        if (open) {
            layersChanged(canvas.layers)
        }
        strip.post { placeStrip() }
        checkIcons()
    }

    /** The stack moved: the column shows it and its pictures are re-drawn shortly. */
    private fun layersChanged(stack: LayerStack) {
        // Another layer in the hand ends a selection; a layer hidden or deleted takes its lines out from under one.
        // EVD-m: a paint selection picking the layer its paint is on keeps itself up through that switch.
        if (lastActiveLayer != null && lastActiveLayer != stack.activeId && !canvas.pickingPaintLayer) endSelection()
        // Paint selected on a layer that is then hidden: the box would move and delete what nobody can see.
        else if (!stack.shows(stack.activeId) && selection?.tool?.selection is SelectionState.Pixels) endSelection()
        lastActiveLayer = stack.activeId
        selection?.tool?.let { tool -> selectionHost?.let { SelectionSync.afterLinesChanged(tool, it) } }
        canvas.maxLayers = budget()
        updateLayerPreviewAspect(boardController?.selectedBounds)
        updateAnimationLayerMarkers()
        column.show(stack, canvas.maxLayers, canvas.editingMask)
        refreshThumbs()
    }

    /** Joybot's hands (JoybotHands): what this screen lends them. Runs on the UI thread. */
    private val joybotEnv = object : JoybotEnv {
        override val canvas: JbCanvasView get() = this@JoyBrushActivity.canvas
        override fun ready() = !loadingDrawing && !replacingDrawing && !recoveringDrawing && !canvas.needsRecovery && !destroyed
        override fun brushes(): List<BrushPreset> = tunedBrushes()
        override fun tools(): ToolMemory = tools
        override fun setTools(next: ToolMemory) { tools = next; applyTool() }
        // P064: the brush maker tunes through the settings sheet's own saved positions and saves into Supplies/Brushes.
        override fun tuningOf(id: String): Map<String, Float> = tuning[id] ?: emptyMap()
        override fun setTuning(id: String, positions: Map<String, Float>) {
            tuning = tuning + (id to positions)
            applyTool()
            prefs.edit().putString(PREF_TUNING, BrushTuning.encode(tuning)).apply()
        }
        override fun brushImages(p: BrushPreset): cc.joycreator.joybrush.core.brush.FrozenBrushPngs? =
            brushImports.imagesFor(p) ?: super.brushImages(p)
        override fun saveBrush(p: BrushPreset, images: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?,
                               done: (BrushPreset?, String?) -> Unit) = brushImports.save(p, images, done)
        override fun colourChanged() = refreshColour()
        override fun selectedBoardId(): String? = boardController?.selectedBoardId
        override fun drawingName(): String? = workingFile()?.let { f ->
            cc.joycreator.joybrush.android.library.DrawingLibrary.list(this@JoyBrushActivity).firstOrNull { it.file == f.name }?.name
        }
        // BOT4-b: the top bar's Undo / Redo, the Guides menu, the Paper sheet and Send to Studio, as the buttons do them.
        override fun canUndo() = guideHistory.canUndo(canvasCanUndo)
        override fun canRedo() = guideHistory.canRedo(canvasCanRedo)
        override fun nextStep(redo: Boolean, done: (String?, String?) -> Unit) =
            if (guideHistory.nextIsGuide(redo)) done("a change to the guides", null) else canvas.nextStepWords(redo, done)
        // JB-FINGERS: the finger and pen modes, changed by asking.
        override fun fingers(words: String) = fingerModes.hear(words)
        override fun fingersWould(words: String) = fingerModes.hear(words, only = true)
        override fun fingersUndoId() = fingerModes.changeId
        override fun fingersUndo(id: Long) = fingerModes.undoChange(id)
        override fun fingerModes() = this@JoyBrushActivity.fingerModes.modes.modes.map { it.name }
        override fun fingerMode() = this@JoyBrushActivity.fingerModes.modes.current.name
        /** BOT-g1: the old menu's rows, for his conversation. */
        override fun menu(open: String?, show: (String?) -> Unit, close: () -> Unit): View? {
            if (lockedSketch) return null
            val g = open?.let { cc.joycreator.joybrush.android.chrome.JbMenuGroups.of(it) }
            return menuCard(g, { if (!destroyed) show(it?.id) }, { act -> close(); whenInFront(act) })
        }
        /** The chat is only just closing: what is asked for on the drawing waits until this window is in front. */
        private fun whenInFront(act: () -> Unit, tries: Int = 0) {
            if (destroyed) return
            if (tries < 80 && (!hasWindowFocus() || !joybotBtn.isLaidOut)) { joybotBtn.postDelayed({ whenInFront(act, tries + 1) }, 50); return }
            act()
        }
        override fun guides(): GuideSettings = guides
        override fun setGuides(next: GuideSettings) { popovers.close(); guides = next; guidesChanged() }
        override fun launchGuide(name: String): GuideSettings? = guideOf(name).takeIf { it != guides }
        override fun paperChanged() { noteChange(); refreshPaper(canvas.documentPaper) }
        override fun sendToStudio(): String? {
            val doc = canvas.boardDocument ?: return "The drawing is still opening; try again in a moment."
            val page = if (studioReturn != null) doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id else null
            return startSendToStudio(doc, page, prefs.getBoolean(PREF_EXPORT_WITH_PAPER, true))
        }
        override fun sendBoard(board: String?, spriteLab: Boolean): String {
            val doc = canvas.boardDocument ?: throw HandsException("The drawing is still opening; try again in a moment.")
            val boards = doc.boards
            if (boards.isEmpty()) throw HandsException("This drawing has no boards. Make an animation first (joybrush_frames \"new board <name>\").")
            val names = boards.joinToString { "“${it.name}”" }
            val hit = if (!board.isNullOrBlank()) {
                val q = board.trim().lowercase(java.util.Locale.US)
                boards.firstOrNull { it.name.lowercase(java.util.Locale.US) == q }
                    ?: boards.filter { it.name.lowercase(java.util.Locale.US).contains(q) }.let { m ->
                        if (m.size > 1) throw HandsException("Several boards match “$board”: ${m.joinToString { it.name }}.")
                        m.firstOrNull()
                    } ?: throw HandsException("No board is called “$board”. Boards: $names.")
            } else boards.firstOrNull { it.id == boardController?.selectedBoardId }
                ?: boards.filter { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION }.singleOrNull()
                ?: throw HandsException("Which board? Boards: $names.")
            val animation = hit.kind == cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION
            if (animation && hit.frames.isEmpty()) throw HandsException("“${hit.name}” has no frames yet.")
            val first = hit.frames.firstOrNull()?.id ?: hit.id
            val last = hit.frames.lastOrNull()?.id ?: hit.id
            val format = if (spriteLab) cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.SPRITE_LAB
                else cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.STUDIO
            val scope = if (animation) cc.joycreator.joybrush.core.chrome.BoardExportLayout.Scope.ANIMATION
                else cc.joycreator.joybrush.core.chrome.BoardExportLayout.Scope.BOARD
            val target = try {
                cc.joycreator.joybrush.androidkit.io.BoardExportRequest.capture(doc,
                    cc.joycreator.joybrush.core.chrome.BoardExportLayout.Choice(hit.id, scope, format, first, first, last),
                    prefs.getBoolean(PREF_EXPORT_WITH_PAPER, true))
            } catch (x: Exception) { throw HandsException(x.message ?: "That board can't be sent.") }
            popovers.close()
            toast("Preparing board…"); requestExport(SaveDest.BoardHandoff(target))
            val room = if (spriteLab) "Sprite Lab" else "Studio"
            return if (animation) "Sending the animation “${hit.name}” (${hit.frames.size} frames at ${Math.round(hit.fps)} fps) to $room as a sprite sheet; $room opens with it" +
                (if (spriteLab) "." else " and asks where it goes. In Studio it plays as a sprite (place_sprite / set_sprite_playback change it).")
                else "Sending the board “${hit.name}” to $room as a picture; $room opens with it."
        }
        override fun selectTool() = selection?.tool
        override fun traceToLines(loop: List<cc.joycreator.joybrush.core.shape.Pt>, keepPaint: Boolean, report: (String, Boolean) -> Unit): Boolean {
            val s = selection ?: return false
            s.traceToLines(loop, keepPaint, report); return true
        }
        override fun brushCanMakeLines(): Boolean = BrushLinePreferences.canSwitch(canvas.preset)
        override fun pastePicture(clip: cc.joycreator.joybrush.androidkit.select.PaintClip): String? {
            val s = selection ?: return "The Select tool isn't ready yet; try again in a moment."
            return s.pasteOwnPaint(clip)
        }
        /** BOT4-c: the picture the Export menu would make, cut to [region] (null = the painted part), off the file thread. */
        override fun regionPicture(region: cc.joycreator.joybrush.core.doc.RectPx?, paper: Boolean, done: (ByteArray?, String?) -> Unit) {
            canvas.snapshotPicture({ snap ->
                fileIo.execute {
                    try {
                        val shown = cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(snap)   // lines as they look, as Export does
                        val r = region ?: cc.joycreator.joybrush.androidkit.io.ExportPicture.wholeDrawing(shown)
                        done(CanvasPng.encodeRegion(shown, r, paper), null)
                    } catch (_: OutOfMemoryError) {
                        done(null, "This phone has too little memory to make that picture; try a smaller region.")
                    } catch (e: Exception) {
                        done(null, e.message ?: "The picture could not be made.")
                    }
                }
            }, { why -> done(null, "Could not read the drawing: $why") })
        }
    }

    private fun updateAnimationLayerMarkers() {
        if(::column.isInitialized) column.setAnimationBoard(canvas.boardDocument,boardController?.selectedBoardId)
    }

    private fun updateLayerPreviewAspect(bounds: cc.joycreator.joybrush.core.doc.RectPx?) {
        val width = bounds?.w ?: canvas.pageWidth
        val height = bounds?.h ?: canvas.pageHeight
        if (width > 0 && height > 0) column.pageAspect = width.toFloat() / height
    }

    /** How many layers this phone may hold, from its RAM and the page (core's [LayerBudget]). */
    private fun budget(): Int {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        canvas.mediaBudgetBytes = LayerBudget.mediaBudgetBytes(info.totalMem)
        canvas.savePaintBudgetBytes = LayerBudget.savePaintBudgetBytes(Runtime.getRuntime().maxMemory())
        return LayerBudget.maxLayers(info.totalMem, canvas.pageWidth, canvas.pageHeight)
    }

    private fun refreshThumbs() {
        if (!columnOpen || thumbsPending) return
        thumbsPending = true
        ui.postDelayed(thumbsNow, THUMBS_AFTER_MS)
    }

    private val thumbsNow = Runnable {
        thumbsPending = false
        val (w, h) = column.thumbSize()
        val revision = boardThumbnailRevision
        val bounds = boardController?.selectedBounds
        canvas.layerThumbnails(canvas.layers.layers.map { it.id }, w, h, bounds) { pixels ->
            if (revision != boardThumbnailRevision || destroyed) return@layerThumbnails
            val bitmaps = pixels.mapValues { (_, argb) -> Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888) }
            column.setThumbnails(bitmaps)
        }
        // Which layers hold editable lines: their cells wear the lines mark (Concepts parity item 5).
        canvas.layersWithLines(canvas.layers.layers.map { it.id }) { ids ->
            if (revision != boardThumbnailRevision || destroyed) return@layersWithLines
            column.setLinedLayers(ids)
        }
        // And the masks, keyed back to their layers (JB-2.23).
        val masked = canvas.layers.layers.filter { it.hasMask }.map { it.id }
        if (masked.isNotEmpty()) canvas.layerThumbnails(masked.map { maskStoreId(it) }, w, h, bounds) { pixels ->
            if (revision != boardThumbnailRevision || destroyed) return@layerThumbnails
            column.setMaskThumbnails(pixels.entries.associate { (store, argb) ->
                store.removeSuffix(maskStoreId("")) to Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
            })
        }
    }

    /**
     * One layer's panel, beside its cell: its name, its opacity, its blend mode, and what can be done to it. Delete is the
     * one destructive row and wears the red dot; Undo brings a deleted layer back, pixels and all.
     */
    private fun layerPanel(id: String, anchor: View) {
        val layer = canvas.layers[id] ?: return
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val name = android.widget.EditText(this).apply {
            setText(layer.name)
            setSingleLine()
            textSize = 14f
            setTextColor(kit.p.drawerInk)
            background = null
            setPadding(dp(8), 0, dp(8), 0)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            kit.label(this, "Layer name")
        }
        // A blank name is said no to once, and the field goes back to the name the layer keeps (so the focus loss that
        // follows the Done key sees an unchanged name and stays quiet). An unchanged name is never sent (no empty undo step).
        fun commitName() {
            val typed = name.text.toString()
            if (typed == canvas.layers[id]?.name) return
            canvas.renameLayer(id, typed)
            if (typed.isBlank()) name.setText(canvas.layers[id]?.name ?: layer.name)
        }
        name.setOnEditorActionListener { v, _, _ -> commitName(); v.clearFocus(); false }
        name.setOnFocusChangeListener { _, has -> if (!has) commitName() }
        // UI-JBRAND X/Cancel/Done: layer options are a LIVE panel (every row acts at once), so they close with a ✓ at top
        // right, never an ✕; closing any way (✓, a tap outside) keeps a name still being typed.
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        top.addView(name, LinearLayout.LayoutParams(0, dp(40), 1f))
        top.addView(kit.doneTick("Done: close the layer options. Every change is already made; Undo takes it back") { popovers.close() },
            LinearLayout.LayoutParams(WRAP, WRAP))
        box.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        // Opacity: shown live while the finger is on it, ONE undo step when it lets go.
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val value = drawerText("${Math.round(layer.opacity * 100)}%", 12f).apply { typeface = cc.joycreator.joybrush.android.chrome.JbType.mono(context) }
        head.addView(drawerText("Opacity", 13f).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }, LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(value, LinearLayout.LayoutParams(WRAP, WRAP))
        box.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(8), dp(4), dp(8), 0) })
        var before: LayerStack? = null
        box.addView(SeekBar(this).apply {
            tintSlider(this)
            max = 100
            progress = Math.round(layer.opacity * 100)
            kit.label(this, "Layer opacity")
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    value.text = "$progress%"
                    canvas.previewLayerOpacity(id, progress / 100f)
                }

                override fun onStartTrackingTouch(bar: SeekBar) {
                    before = canvas.layers
                }

                override fun onStopTrackingTouch(bar: SeekBar) {
                    canvas.commitLayerOpacity(before ?: canvas.layers, id, bar.progress / 100f)
                    before = null
                }
            })
        }, LinearLayout.LayoutParams(MATCH, dp(40)))

        box.addView(menuRow("Blend: ${BlendNames.name(layer.blend)}  ›", "Choose how this layer mixes with the ones below") {
            blendList(id, column.cellFor(id) ?: anchor)
        })
        // JB-2.23: the mask, and the clip.
        if (!layer.hasMask) {
            box.addView(menuRow("Add mask", "Add a mask to this layer — paint dark on it to hide, light to show") {
                canvas.selectLayer(id)
                canvas.addMask(id)
                if (canvas.editingMask) toast("Painting on the mask: dark hides, light shows")
            })
        } else {
            val onMask = canvas.editingMask && canvas.activeLayerId == id
            box.addView(menuRow(if (onMask) "Paint on the layer" else "Paint on the mask",
                if (onMask) "Go back to painting the layer's colours" else "Paint the mask: dark hides, light shows") {
                canvas.selectLayer(id)
                canvas.setEditingMask(!onMask)
            })
            box.addView(menuRow("Delete mask", "Throw the mask away — Undo brings it back", dot = kit.p.stateDestroy) { canvas.deleteMask(id) })
        }
        if (canvas.layers.indexOf(id) > 0) {
            box.addView(menuRow(if (layer.clip) "Unclip" else "Clip to layer below",
                if (layer.clip) "Show this layer everywhere again" else "Show this layer only where the layer below has paint") {
                canvas.setClip(id, !layer.clip)
            })
        }
        box.addView(menuRow(if (layer.visible) "Hide" else "Show", if (layer.visible) "Hide this layer" else "Show this layer") {
            canvas.setLayerVisible(id, !layer.visible)
        })
        box.addView(menuRow(if (layer.locked) "Unlock" else "Lock",
            if (layer.locked) "Let this layer's paint, lines and mask change again"
            else "Keep this layer's paint, lines and mask from changing; its opacity, blend and visibility still change") {
            canvas.setLayerLocked(id, !layer.locked)
        })
        val selectionRows = SelectLayerMenu.model(id, canvas.layers, canvas.lineSnapshot,
            (selection?.tool?.selection as? SelectionState.Lines)?.ids.orEmpty(),
            selectionHost?.visibleLines().orEmpty(), selection?.tool?.state?.pickLocked == true, canvas.boardDocument)
        if (selectionRows.selectAll.isNotEmpty()) box.addView(menuRow("Select all lines", "Select every pickable line on this layer") {
            popovers.close(); canvas.selectLayer(id)
            selection?.tool?.let { it.updateView(canvas.view); it.selectAddresses(selectionRows.selectAll) }
        })
        if (selectionRows.bake.isNotEmpty()) box.addView(menuRow("Rasterize Down", "Turn the selected lines on this layer, or all its lines, into pixels. Undo brings them back") {
            popovers.close(); selectionHost?.bakeLines(selectionRows.bake)
        })
        if (selectionRows.flattenLower) box.addView(menuRow("Flatten Lower", "Turn this layer and every layer below into one pixel layer. Undo brings them back") {
            popovers.close(); canvas.flattenLower(id)
        })
        box.addView(menuRow("Duplicate", "Make a copy of this layer above it") { canvas.duplicateLayer(id) })
        if (canvas.layers.indexOf(id) > 0) {
            box.addView(menuRow("Merge down", "Merge this layer into the one under it. Undo brings both back") {
                popovers.close(); canvas.mergeDown(id, boardController?.selectedBoardId)
            })
        }
        if (canvas.layerText(id) != null) {
            // GOTO-d: a text layer's words change from here or from the Text button; Flatten text makes them plain paint.
            box.addView(menuRow(getString(cc.joycreator.joybrush.android.R.string.jb_text_edit_menu), getString(cc.joycreator.joybrush.android.R.string.jb_text_edit_menu_label)) {
                popovers.close(); canvas.selectLayer(id); textTool().open()
            })
            box.addView(menuRow(getString(cc.joycreator.joybrush.android.R.string.jb_text_flatten_menu), getString(cc.joycreator.joybrush.android.R.string.jb_text_flatten_label)) {
                popovers.close(); textTool().flatten(id)
            })
        }
        box.addView(menuRow("Freeze layer", "Turn this layer's editable lines and realistic paint into plain pixels; frees memory. Undo brings them back") {
            popovers.close(); canvas.freezeLayer(id)
        })
        box.addView(menuRow("Flatten", "Freeze every visible layer into one, exactly as it looks. Undo brings them back") {
            popovers.close(); flattenAsking(anchor)
        })
        box.addView(menuRow("Clear layer", "Empty this layer — Undo brings it back") {
            canvas.selectLayer(id)
            endSelection(); canvas.clearCanvas()
        })
        box.addView(menuRow("Delete layer", "Delete this layer — Undo brings it back", dot = kit.p.stateDestroy) { canvas.deleteLayer(id) })
        popovers.show(box, anchor, Popovers.Side.BESIDE, widthDp = 220f, onClosed = { if (canvas.layers[id] != null) commitName() })
    }

    /** All 27 blend modes, in the groups painters know, the current one ringed. Picking one is ONE undo step. */
    private fun blendList(id: String, anchor: View) {
        val current = canvas.layers[id]?.blend ?: BlendMode.NORMAL
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for ((group, modes) in BlendNames.GROUPS) {
            list.addView(drawerText(group.uppercase(Locale.ROOT), 10f).apply {
                setTextColor(kit.p.drawerDim)
                letterSpacing = 0.12f
                setPadding(dp(10), dp(8), dp(10), dp(2))
            })
            for (m in modes) {
                val row = menuRow(BlendNames.name(m), "Blend mode ${BlendNames.name(m)}") { canvas.setLayerBlend(id, m) }
                if (m == current) row.background = GradientDrawable().apply {
                    cornerRadius = kit.dp(10f)
                    setColor(kit.ink(0.10f))
                    setStroke(kit.dpi(1.5f), kit.p.stateSelected)
                }
                list.addView(row)
            }
        }
        val scroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        val maxH = (resources.displayMetrics.heightPixels * 0.6f).toInt()
        val holder = FrameLayout(this)
        holder.addView(scroll, FrameLayout.LayoutParams(MATCH, WRAP))
        holder.layoutParams = FrameLayout.LayoutParams(MATCH, WRAP)
        scroll.layoutParams = FrameLayout.LayoutParams(MATCH, maxH)
        popovers.show(holder, anchor, Popovers.Side.BESIDE, widthDp = 200f)
    }

    // ── guides (JB-2.12) ──

    /** The guides changed: the overlay draws them, the canvas snaps to them, the app remembers them. */
    private fun guidesChanged() {
        guideOverlay.settings = guides
        // A finished edit (finger up, slider let go, toggle) is one Undo step; the drag's frames in between never get here.
        if (guides != committedGuides) {
            touched = true
            guideHistory.noteGuide(committedGuides, guides)
            committedGuides = guides
            if (::undoBtn.isInitialized) updateHistoryButtons(canvasCanUndo, canvasCanRedo)
        }
        canvas.snapTo = if (guides.snapEnabled) guides.all() else emptyList()
        // The symmetry line is not one of guides.all(): the pen copies across it, it never snaps to it.
        canvas.symmetryGuide = guides.symmetry
        guidesBtn.on = !guides.isEmpty
        // The symmetry crosses into the prefs HERE and nowhere else: GuideSettings.encode() writes the "sym" line (the
        // persistence lane), so every symmetry change only has to reach guidesChanged() to be remembered.
        if (!guidesNotSaved) prefs.edit().putString(PREF_GUIDES, guides.encode()).apply()
        if (guides.isEmpty) setAdjustingGuides(false)
        symmetryWidget.settings = guides
        placeSymmetryWidget()
    }

    /** The handles out (drag the perspective points and the ruler's ends) and a Done pill; or put away. */
    /** A bench run with `jb_no_guides`: the guides are the run's own and are never remembered. */
    private var guidesNotSaved = false

    private fun setAdjustingGuides(on: Boolean) {
        val can = on && (guides.perspective != null || guides.tracers.isNotEmpty() || guides.symmetry != null)
        guideOverlay.adjusting = can
        guideDone.visibility = if (can) View.VISIBLE else View.GONE
        startLineAllowed()
    }

    /** Puts the symmetry widget beside the line's middle, on the screen. */
    private fun placeSymmetryWidget() {
        val sym = guides.symmetry ?: return
        val mx = ((sym.a.x + sym.b.x) / 2.0).toFloat()
        val my = ((sym.a.y + sym.b.y) / 2.0).toFloat()
        val (sx, sy) = canvas.view.docToScreen(mx, my)
        symmetryWidget.placeBeside(sx, sy)
    }

    /** Where the screen's own corners are on the page, so a new guide lands where the person is looking. */
    private fun screenOnPage(fx: Float, fy: Float): Pt {
        val (x, y) = canvas.view.screenToDoc(canvas.width * fx, canvas.height * fy)
        return Pt(x.toDouble(), y.toDouble())
    }

    /** A perspective guide with [n] vanishing points, placed the way painters start: on a horizon 40% down the screen. */
    private fun perspectiveOf(n: Int): Guide.Perspective = Guide.Perspective(when (n) {
        1 -> listOf(screenOnPage(0.5f, 0.4f))
        2 -> listOf(screenOnPage(-0.4f, 0.4f), screenOnPage(1.4f, 0.4f))
        else -> listOf(screenOnPage(-0.4f, 0.4f), screenOnPage(1.4f, 0.4f), screenOnPage(0.5f, 2.2f))
    })

    /**
     * Tools (owner 11-15): two sections of its own. Boards (moved out of the ⋯ menu): the Boards list, and a new Image,
     * Animation, Sprite or Tile board, dragged out as before. Rulers and guides: grid, isometric, perspective, ruler,
     * symmetry and radial symmetry. Icons from ICON-1 (studiokit drawables, wired by name).
     */
    private fun toolsPanel(anchor: View) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        menuHeading(box, "Boards")
        box.addView(menuRow("Boards…", "Every board in this drawing: select one, play the clips, export", icon = com.fadcam.studiokit.R.drawable.ic_board_all) { popovers.close(); boardController?.showMenu() })
        for ((name, kind, tile) in listOf(
            Triple("Image board", cc.joycreator.joybrush.core.doc.BoardKind.CANVAS, false),
            Triple("Animation board", cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION, false),
            Triple("Sprite board", cc.joycreator.joybrush.core.doc.BoardKind.SPRITE, false),
            Triple("Tile board", cc.joycreator.joybrush.core.doc.BoardKind.CANVAS, true),
            Triple("Document board", cc.joycreator.joybrush.core.doc.BoardKind.DOCUMENT, false),
        )) box.addView(menuRow(name, if (kind == cc.joycreator.joybrush.core.doc.BoardKind.DOCUMENT)
                "New document board: drag out where it goes, then choose a Markdown or text file; a finger scrolls it, your paint goes over it"
                else "New ${name.lowercase()}: drag out where it goes", icon = when {
            tile -> com.fadcam.studiokit.R.drawable.ic_board_tile
            kind == cc.joycreator.joybrush.core.doc.BoardKind.DOCUMENT -> R.drawable.ic_jb_board_document
            kind == cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION -> com.fadcam.studiokit.R.drawable.ic_board_animation
            kind == cc.joycreator.joybrush.core.doc.BoardKind.SPRITE -> com.fadcam.studiokit.R.drawable.ic_board_sprite
            else -> com.fadcam.studiokit.R.drawable.ic_board_image
        }) {
            popovers.close(); boardController?.startPlacing(kind, tile)
        })
        menuHeading(box, "Rulers and guides")
        val g = guides
        box.addView(menuRow("Grid", "A square grid over the drawing", icon = com.fadcam.studiokit.R.drawable.ic_tool_grid, on = g.grid != null) {
            guides = guides.copy(grid = if (guides.grid != null) null else GuideSettings.DEFAULT_GRID)
            guidesChanged()
        })
        g.grid?.let { grid ->
            // The grid's size, on a log scale from 10 to 1000 document px.
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val value = drawerText("${Math.round(grid.spacing)} px", 12f).apply { typeface = cc.joycreator.joybrush.android.chrome.JbType.mono(context) }
            head.addView(drawerText("Grid size", 13f), LinearLayout.LayoutParams(0, WRAP, 1f))
            head.addView(value, LinearLayout.LayoutParams(WRAP, WRAP))
            box.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(10), 0, dp(10), 0) })
            fun toPx(p: Int) = 10.0 * Math.pow(100.0, p / 100.0)
            box.addView(SeekBar(this).apply {
                tintSlider(this)
                max = 100
                progress = (Math.log10(grid.spacing / 10.0) / 2.0 * 100).toInt().coerceIn(0, 100)
                kit.label(this, "Grid size")
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val px = Math.round(toPx(progress)).toDouble()
                        value.text = "${px.toInt()} px"
                        guides = guides.copy(grid = guides.grid?.copy(spacing = px))
                        guideOverlay.settings = guides
                    }

                    override fun onStartTrackingTouch(bar: SeekBar) {
                        // nothing to do
                    }

                    override fun onStopTrackingTouch(bar: SeekBar) = guidesChanged()
                })
            }, LinearLayout.LayoutParams(MATCH, dp(40)))
        }
        box.addView(menuRow("Isometric", "An isometric grid: lines at 30° either way and upright", icon = com.fadcam.studiokit.R.drawable.ic_tool_isogrid, on = g.isometric != null) {
            guides = guides.copy(isometric = if (guides.isometric != null) null else Guide.Isometric(60.0))
            guidesChanged()
        })
        // Perspective: off, one, two or three points. Choosing one puts the handles out to place them.
        val now = g.perspective?.vanishingPoints?.size ?: 0
        for (n in 1..3) {
            val name = "Perspective, $n point" + (if (n > 1) "s" else "")
            box.addView(menuRow(name, "$name — drag the points where you want them",
                icon = when (n) { 1 -> com.fadcam.studiokit.R.drawable.ic_tool_persp1; 2 -> com.fadcam.studiokit.R.drawable.ic_tool_persp2; else -> com.fadcam.studiokit.R.drawable.ic_tool_persp3 }, on = now == n) {
                guides = guides.copy(perspective = if (now == n) null else perspectiveOf(n))
                guidesChanged()
                if (now != n) setAdjustingGuides(true)
            })
        }
        val hasRuler = g.tracers.any { it is Guide.Ruler }
        box.addView(menuRow("Ruler", "A straight edge to draw along — drag its ends", icon = com.fadcam.studiokit.R.drawable.ic_tool_ruler, on = hasRuler) {
            guides = if (hasRuler) guides.copy(tracers = guides.tracers.filterNot { it is Guide.Ruler })
            else guides.copy(tracers = guides.tracers + Guide.Ruler(screenOnPage(0.2f, 0.5f), screenOnPage(0.8f, 0.5f)))
            guidesChanged()
            if (!hasRuler) setAdjustingGuides(true)
        })
        // Symmetry: a line the brush is copied across. It is live at once — no hoops, pick it and paint.
        val hasSymmetry = g.symmetry != null && (g.symmetry?.count ?: 0) < 3
        box.addView(menuRow("Symmetry",
            "A line the brush is mirrored across — drag its ends, drag its body, or turn it with two fingers",
            icon = com.fadcam.studiokit.R.drawable.ic_tool_symmetry, on = hasSymmetry) {
            guides = if (hasSymmetry) guides.copy(symmetry = null) else guides.copy(symmetry = guideOf("symmetry").symmetry)
            guidesChanged()
        })
        // Radial symmetry (owner 11-15): copies turned around the line's middle, six to start; the +/- on the line's
        // widget sets how many, as for any symmetry.
        val hasRadial = (g.symmetry?.count ?: 0) >= 3
        box.addView(menuRow("Radial symmetry",
            "The brush copied around a centre, like a flower or a mandala — drag the line to move the centre",
            icon = com.fadcam.studiokit.R.drawable.ic_tool_radial, on = hasRadial) {
            guides = if (hasRadial) guides.copy(symmetry = null) else guides.copy(symmetry = guideOf("radial").symmetry)
            guidesChanged()
        })
        if (!g.isEmpty) {
            box.addView(menuRow(if (g.snapEnabled) "Snap to guides  ✓" else "Snap to guides",
                "Pull strokes onto the guides — off keeps the lines and lets the pen go free") {
                guides = guides.copy(snapEnabled = !guides.snapEnabled)
                guidesChanged()
            })
            if (g.perspective != null || g.tracers.isNotEmpty() || g.symmetry != null) {
                box.addView(menuRow("Move guides…", "Drag the perspective points, the ruler's ends and the symmetry line") { setAdjustingGuides(true) })
            }
            box.addView(menuRow("Clear guides", "Turn every guide off") {
                // The symmetry goes with them: a new one is put down from scratch.
                guides = GuideSettings(snapEnabled = guides.snapEnabled, symmetry = null)
                guidesChanged()
            })
        }
        popovers.show(scrollingBelow(box, anchor), anchor, Popovers.Side.BELOW, widthDp = 230f)
    }

    /**
     * The guides with one more turned on by its launch name ([JoyBrushLaunch.GUIDES]): the same guide the Tools rows
     * put down.
     */
    private fun guideOf(name: String): GuideSettings = when (name) {
        "grid" -> guides.copy(grid = guides.grid ?: GuideSettings.DEFAULT_GRID)
        "isometric" -> guides.copy(isometric = guides.isometric ?: Guide.Isometric(60.0))
        "perspective-1" -> guides.copy(perspective = perspectiveOf(1))
        "perspective-2" -> guides.copy(perspective = perspectiveOf(2))
        "perspective-3" -> guides.copy(perspective = perspectiveOf(3))
        "ruler" -> if (guides.tracers.any { it is Guide.Ruler }) guides
            else guides.copy(tracers = guides.tracers + Guide.Ruler(screenOnPage(0.2f, 0.5f), screenOnPage(0.8f, 0.5f)))
        "symmetry" -> guides.copy(symmetry = Guide.Symmetry(screenOnPage(0.5f, 0.15f), screenOnPage(0.5f, 0.85f), count = 2))
        "radial" -> guides.copy(symmetry = Guide.Symmetry(screenOnPage(0.5f, 0.35f), screenOnPage(0.5f, 0.65f), count = 6))
        else -> guides
    }

    /**
     * BOT-7: a drawing opened with a board preset ([JoyBrushLaunch]) gets its board and guide once it is on screen.
     * Taken from the Intent once, so a screen rebuilt later does not make a second board.
     */
    private fun applyLaunchPreset() {
        val p = JoyBrushLaunch.presetOf(intent) ?: return
        JoyBrushLaunch.clear(intent)
        p.guide?.let { guides = guideOf(it); guidesChanged() }
        val board = p.board ?: return
        val (w, h) = p.aspectParts() ?: return
        val kind = when (board) {
            "animation" -> cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION
            "sprite" -> cc.joycreator.joybrush.core.doc.BoardKind.SPRITE
            else -> cc.joycreator.joybrush.core.doc.BoardKind.CANVAS
        }
        val name = p.name?.takeIf { it.isNotBlank() } ?: board.replaceFirstChar { it.uppercase() }
        val columns = p.columns ?: if (board == "sprite") 4 else 1
        val rows = p.rows ?: 1
        // A chosen pixel size: a tile's side, or a sprite's cells (kept to a board of at most 8192 px a side).
        val exact = when {
            board == "tile" && p.tilePx != null -> p.tilePx to p.tilePx
            board == "sprite" && p.cellPx != null && columns * p.cellPx <= 8192 && rows * p.cellPx <= 8192 -> columns * p.cellPx to rows * p.cellPx
            else -> null
        }
        boardController?.createPreset(kind, name, w, h, p.fps?.toFloat(), columns = columns, rows = rows, tile = board == "tile", exact = exact)
    }

    // ── the pinned reference (owner decision 3) ──

    private fun pinTapped() {
        if (reference.bitmap == null) { askForReference(); return }
        val show = reference.visibility != View.VISIBLE
        reference.visibility = if (show) View.VISIBLE else View.GONE
        startLineAllowed()
        pinBtn.on = show
        prefs.edit().putBoolean(PREF_REF_SHOWN, show).apply()
        checkIcons()
    }

    private fun referenceMenu() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(menuRow(if (reference.bitmap == null) "Pin a picture…" else "Change picture…", "Choose the reference picture") { askForReference() })
        if (reference.bitmap != null) {
            box.addView(menuRow("Put it back", "Move the reference picture back to the corner") { reference.putBack() })
            box.addView(menuRow("Remove picture", "Unpin the reference picture") { removeReference() })
        }
        popovers.show(box, pinBtn, Popovers.Side.BELOW, widthDp = 200f)
    }

    private fun askForReference() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        launch(intent, REQUEST_REFERENCE)
    }

    /** A picture was chosen: kept by its address (not copied), so it survives the screen closing but costs no space. */
    private fun pinReference(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // A provider that will not let us keep it still shows it now; it just will not come back next visit.
        }
        referenceIo.execute { pinnedCopy.forget() }   // the last pin's copy, never shown for this one
        loadReference(uri, null, shown = true)
        prefs.edit().putString(PREF_REF_URI, uri.toString()).remove(PREF_REF_PLACE).putBoolean(PREF_REF_SHOWN, true).apply()
    }

    private fun restoreReference() {
        val uri = prefs.getString(PREF_REF_URI, null)?.let { Uri.parse(it) } ?: return
        val place = prefs.getString(PREF_REF_PLACE, null)?.split(' ')?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 9 }?.toFloatArray()
        loadReference(uri, place, shown = prefs.getBoolean(PREF_REF_SHOWN, true), quietIfGone = true)
    }

    /** Decoded on the writer thread, at most [REFERENCE_MAX_PX] on its long side, turned the right way up. */
    private fun loadReference(uri: Uri, place: FloatArray?, shown: Boolean, quietIfGone: Boolean = false) {
        // Only the newest ask is shown: a slow photo must not land over one chosen after it, or after the pin was taken off.
        val ask = ++referenceAsk
        referenceIo.execute {
            val linked = try { decodeReference(uri) } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
            // A pin from an earlier visit whose address stopped answering is shown from the app's own copy.
            val bmp = linked ?: if (quietIfGone) runCatching { pinnedCopy.read() }.getOrNull() else null
            if (linked != null) pinnedCopy.keep(linked)
            ui.post {
                if (destroyed || ask != referenceAsk) return@post
                if (bmp == null) {
                    if (!quietIfGone) toast("That picture could not be opened")
                    else { removeReference(); toast("Your pinned reference picture can't be found any more. Pin it again from the pin button.") }
                    return@post
                }
                reference.setPicture(bmp, place)
                reference.visibility = if (shown) View.VISIBLE else View.GONE
                startLineAllowed()
                pinBtn.on = shown
                checkIcons()
            }
        }
    }

    private fun decodeReference(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            val src = ImageDecoder.createSource(contentResolver, uri)
            return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val long = maxOf(info.size.width, info.size.height)
                if (long > REFERENCE_MAX_PX) {
                    val s = REFERENCE_MAX_PX.toFloat() / long
                    decoder.setTargetSize(Math.max(1, Math.round(info.size.width * s)), Math.max(1, Math.round(info.size.height * s)))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= REFERENCE_MAX_PX) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun saveReferencePlace() {
        prefs.edit().putString(PREF_REF_PLACE, reference.placement().joinToString(" ")).apply()
    }

    private var referenceAsk = 0

    private fun removeReference() {
        referenceAsk++
        prefs.getString(PREF_REF_URI, null)?.let { old ->
            try {
                contentResolver.releasePersistableUriPermission(Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                // Never held, or already gone: nothing to give back.
            }
        }
        referenceIo.execute { pinnedCopy.forget() }
        reference.setPicture(null, null)
        startLineAllowed()
        pinBtn.on = false
        prefs.edit().remove(PREF_REF_URI).remove(PREF_REF_PLACE).remove(PREF_REF_SHOWN).apply()
    }

    private val pinnedCopy by lazy { PinnedCopy(filesDir) }

    // ── the top icons read the picture behind them (owner, 2026-09-30) ──

    /**
     * Asks for the top icons to re-read what is behind them, at most once every [ICON_CHECK_MS]: a pan sends dozens of
     * moves a second, and one read per settle is plenty to keep a black icon off black paint.
     */
    private fun checkIcons() {
        if (destroyed) return
        iconBackdropGeneration++
        if (iconCheckPending) return
        iconCheckPending = true
        ui.postDelayed(iconCheck, ICON_CHECK_MS)
    }

    private val iconCheck = Runnable {
        iconCheckPending = false
        readIcons()
    }

    /**
     * Nine points under each icon (a 3 × 3 grid across its face), read from the screen after the next frame, with the
     * pinned reference answering for any point it covers; then [IconContrast] picks each icon's ink.
     */
    private fun readIcons() {
        if (destroyed) return
        val generation = iconBackdropGeneration
        // The top icons, and on the Invisible backing the strip's marks too (UI-JBRAND): both sit bare on the picture.
        val stripMarks = strip.inkTargets()
        val buttons: List<View> = topButtons.filter { it.isShown && it.width > 0 } + stripMarks
        if (buttons.isEmpty()) return
        val here = IntArray(2)
        val there = IntArray(2)
        canvas.getLocationOnScreen(there)
        val step = kit.dp(7f)
        val pts = FloatArray(buttons.size * GRID * GRID * 2)
        var k = 0
        for (b in buttons) {
            b.getLocationOnScreen(here)
            val cx = here[0] - there[0] + b.width / 2f
            val cy = here[1] - there[1] + b.height / 2f
            for (j in -1..1) for (i in -1..1) {
                pts[k++] = cx + i * step
                pts[k++] = cy + j * step
            }
        }
        canvas.sampleScreen(pts) { colours ->
            if (destroyed || generation != iconBackdropGeneration) return@sampleScreen
            val per = GRID * GRID
            val stripInks = ArrayList<cc.joycreator.joybrush.core.chrome.IconInk>()
            for ((n, b) in buttons.withIndex()) {
                val samples = IntArray(per) { m ->
                    val idx = n * per + m
                    reference.colourAt(pts[2 * idx], pts[2 * idx + 1]) ?: colours[idx]
                }
                if (b is TopButton) b.ink = IconContrast.inkFor(samples, if (iconsInked) b.ink else null)
                else stripInks += IconContrast.inkFor(samples, strip.inkOf(b))
            }
            strip.setInks(stripMarks, stripInks)
            iconsInked = true
        }
    }

    /** The strip's swatch and opacity button show the colour the next stroke will use; the hair outlines it. */
    private fun refreshColour() {
        showStripValues()
    }

    /** The Studio's own colour picker (JB-2.03a Decision 1). This Activity wears the Studio's theme, so its bottom sheet looks the same. */
    /**
     * The small colour wheel beside the strip (the mockup's colour popover): the Studio's own hue ring and triangle, the
     * before/after pair under it, and "More colours…" for the Studio's full picker. The drawing stays in view — the full
     * picker's sheet dims it, which is fine for a careful choice and wrong for a quick one.
     */
    private fun openColourPicker() {
        val before = canvas.strokeColor
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val pair = ColourPairView(kit, before) {
            canvas.colorArgb = before
            refreshColour()
            popovers.close()
        }
        val hsv = FloatArray(3)
        Color.colorToHSV(before, hsv)
        val wheel = ColorWheelView(this).apply {
            setHsb(hsv[0], hsv[1], hsv[2])
            kit.label(this, "Colour wheel — turn the ring for the hue, move in the triangle for how rich and how light")
            setListener { h, s, b ->
                val c = Color.HSVToColor(floatArrayOf(h, s, b))
                canvas.colorArgb = c
                pair.now = c
                refreshColour()
            }
        }
        box.addView(wheel, LinearLayout.LayoutParams(dp(WHEEL_DP), dp(WHEEL_DP)))
        box.addView(pair, LinearLayout.LayoutParams(dp(WHEEL_DP) - dp(24), dp(22)).apply { topMargin = dp(8) })
        // W1-P036 / CLR-a: the person's own colour sets (Supplies/Palettes) and installed packs', one tap each, made here.
        val shelf = cc.joycreator.joybrush.android.chrome.PaletteShelf(this, kit, dp(WHEEL_DP), { canvas.strokeColor }, { c ->
            canvas.colorArgb = c
            pair.now = c
            Color.colorToHSV(c, hsv)
            wheel.setHsb(hsv[0], hsv[1], hsv[2])
            refreshColour()
        }, { palettes = it })
        shelf.draw(palettes)
        box.addView(shelf.view)
        box.addView(kit.oneLine(menuRow("More colours…", "Open the full colour picker: sliders, hex, and saved colours") { openFullColourPicker() } as TextView, WHEEL_DP.toFloat()))
        popovers.show(box, strip.swatch, Popovers.Side.BESIDE)
    }

    /** W1-P036: colour sets for the wheel, read again on every return (the person may have edited or added one). */
    @Volatile private var palettes: List<cc.joycreator.joybrush.android.library.SuppliesPalettes.Palette> = emptyList()

    private fun loadPalettes() {
        if (benchMode) return
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute {
            val jf = com.fadcam.joyfolder.android.JoyFolderHome.open(this)
            val list = if (jf == null) emptyList() else try { cc.joycreator.joybrush.android.library.SuppliesPalettes.load(jf) }
                catch (t: Throwable) { android.util.Log.w("JoyBrushSupplies", "palettes not read", t); emptyList() }
            // One line per load, for phone checks.
            android.util.Log.i("JoyBrushSupplies", "palettes: ${list.size}: " +
                list.joinToString { p -> p.name + (p.from?.let { " · $it" } ?: "") + " (" + p.colours.size + ")" })
            runOnUiThread { if (!destroyed) palettes = list }
        }
    }

    /** The Studio's full picker (JB-2.03a Decision 1), one press away from the wheel. */
    private fun openFullColourPicker() {
        // Cancel goes back to the colour in hand when the full picker opened, after everything its live preview tried.
        val start = canvas.strokeColor
        ColorPickerDialog.showSolid(this, "Colour", start,
            { live -> if (live != null) { canvas.colorArgb = live; refreshColour() } },
            { picked ->
                canvas.colorArgb = picked ?: start
                refreshColour()
            })
    }

    /**
     * Tap = the picker. Press and drag off the swatch = the eyedropper (JB-2.03a Decision 2): the ring follows the finger over the
     * drawing, lifting on the drawing takes that colour, and dragging back onto the swatch and lifting changes nothing.
     */
    private inner class ColourPillTouch : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var dragging = false
        private val loc = IntArray(2)

        private fun onCanvas(ev: MotionEvent): Pair<Float, Float> {
            canvas.getLocationOnScreen(loc)
            return Pair(ev.rawX - loc[0], ev.rawY - loc[1])
        }

        private fun overPill(v: View, ev: MotionEvent): Boolean =
            Eyedropper.overPill(ev.x, ev.y, v.width, v.height)

        override fun onTouch(v: View, ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; dragging = false
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val far = Eyedropper.DRAG_OFF_DP * resources.displayMetrics.density
                    if (!dragging && Math.hypot((ev.rawX - downX).toDouble(), (ev.rawY - downY).toDouble()) > far) dragging = true
                    if (dragging) {
                        val (x, y) = onCanvas(ev)
                        // A finger gets the big, lifted ring (owner, 2026-09-30); a pen samples under its tip.
                        canvas.dragEyedropMove(x, y, finger = ev.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) canvas.dragEyedropEnd(take = !overPill(v, ev))
                    else { v.performClick(); if (linesSelected()) openSelectionColour(strip.swatch, canvas.strokeColor) { argb -> recolourSelection(argb) } else openColourPicker() }
                    dragging = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) canvas.dragEyedropEnd(take = false)
                    dragging = false
                }
            }
            return true
        }
    }

    private fun updateHistoryButtons(canUndo: Boolean, canRedo: Boolean) {
        undoBtn.isEnabled = guideHistory.canUndo(canUndo)
        redoBtn.isEnabled = guideHistory.canRedo(canRedo)
    }

    /** JBX-04: the guide edits that Undo and Redo walk through, in order with the drawing's own steps. */
    private val guideHistory = GuideHistory()
    private var committedGuides = GuideSettings.NONE
    private var canvasCanUndo = false
    private var canvasCanRedo = false
    /** Undo/redo presses handed to the canvas whose history report has not come back yet. */
    private var canvasHistoryMoves = 0

    /** True when the step was a guide edit and has been applied here; false hands the press to the canvas. */
    private fun guideStep(move: GuideHistory.Move): Boolean = when (move) {
        is GuideHistory.Move.Guide -> {
            popovers.close()
            guides = move.settings
            committedGuides = guides
            guidesChanged()
            updateHistoryButtons(canvasCanUndo, canvasCanRedo)
            true
        }
        GuideHistory.Move.Canvas -> { canvasHistoryMoves++; false }
    }

    // ── save, open and "save a copy" (JB-0.08b) ─────────────────────────────

    /**
     * The working file: `getExternalFilesDir("joybrush")/current.joybrush`.
     *
     * Its folder goes when the app is uninstalled, which is why "Save a copy…" exists and why
     * documents move to the vault later. Never `adb uninstall` this app (START_HERE rule 3).
     */
    private fun workingFile(): File? {
        benchLifeFile?.let { return it }
        openedDrawing?.let { return it }
        val dir = getExternalFilesDir(WORKING_DIR) ?: return null
        if (!dir.isDirectory && !dir.mkdirs()) return null
        // Which drawing this run works on: the lobby's choice, else the last one (DrawingLibrary). Fixed for the run.
        return (cc.joycreator.joybrush.android.library.DrawingLibrary.fileToOpen(this, intent) ?: File(dir, WORKING_FILE))
            .also { openedDrawing = it; cc.joycreator.joybrush.android.library.DrawingLibrary.held(this, it.name) }
    }

    /** The working file this run settled on; see [workingFile]. */
    private var openedDrawing: File? = null

    /** Something changed on the canvas: (re)start the clock before the autosave ([AUTOSAVE_AFTER_MS]). */
    private fun noteChange() {
        touched = true
        changes += 1
        val news = studioReturn != null && (!owedToStudio || studioRefused)
        if (news) { owedToStudio = true; studioRefused = false }
        if (changes == 1 || news) backWatch.sync()
        ui.removeCallbacks(idleSave)
        ui.postDelayed(idleSave, AUTOSAVE_AFTER_MS)
        // GL history notification can arrive after onStrokeEnded. Ask at that confirmed boundary
        // too, so a first stroke after the minute cannot miss the continuous-paint deadline.
        if (!canvas.strokeInProgress) requestOverdueStrokeSave()
    }

    private fun requestOverdueStrokeSave() {
        if (strokeSaveClock.due(android.os.SystemClock.elapsedRealtime(), changes > 0,
                !destroyed && workingSaveAllowed && !benchMode && !loadingDrawing &&
                    !recoveringDrawing && !replacingDrawing,
                saves.busy || saves.pending > 0)) saves.request(SaveReason.IDLE, SaveDest.Working)
    }

    /**
     * One save, started by the queue: a snapshot on the GL thread, then the write on the writer
     * thread, then [finished] back on the UI thread — exactly once, because [answer] is guarded.
     *
     * A failure says so in words and never claims a success it did not have. The copy path's words
     * are R11's own: a person who picked a destination and watched it fail has to be told that their
     * drawing survived FIRST and the reason second.
     */
    /** What the last working save wrote (JbArchive.SaveMemo), for the next one to carry from. Read and written on the save thread only. */
    @Volatile private var workingSaveMemo: JbArchive.SaveMemo? = null
    /** A working save that read only the changed tiles is being written: if the screen leaves now, the whole picture is kept for it. */
    private var workingSparseInFlight = false

    /**
     * Save thread. On a full phone the room kept aside is given back and the same picture written again, here and not
     * by asking for another save: after Home there is no view left to read a second picture from. Tried again a few
     * times, as a phone this full is also clearing its own caches and more room can turn up.
     */
    private fun writeIntoReserveIfFull(drawing: File, write: () -> Unit) {
        try {
            write()
        } catch (full: Exception) {
            val reserve = cc.joycreator.joybrush.androidkit.io.SpaceReserve.file(drawing)
            val held = reserve.length()
            val out = cc.joycreator.joybrush.androidkit.io.ArchivePlain.noSpace(full) &&
                cc.joycreator.joybrush.androidkit.io.SpaceReserve.release(drawing)
            android.util.Log.w("JoyBrushSave", "no room (${full.javaClass.simpleName}): reserve $held bytes, let go: $out, free ${drawing.parentFile?.usableSpace}")
            if (!out) throw full
            for ((tried, wait) in RESERVE_WAITS_MS.withIndex()) {
                Thread.sleep(wait)
                try { write(); break } catch (again: Exception) {
                    android.util.Log.w("JoyBrushSave", "still no room after $wait ms, free ${drawing.parentFile?.usableSpace}")
                    if (tried == RESERVE_WAITS_MS.lastIndex) throw again
                }
            }
            savedFromReserve = true
        }
    }

    /** An export, a copy or a board hand-off the person asked for. */
    /** The exports in hand, written down so one the app is closed in the middle of is cleaned up and said next time. */
    private val exportNote by lazy { cc.joycreator.joybrush.android.board.ExportNote(applicationContext) }

    /** The place the person can see [dest] in: a file or folder they chose, or the file bound for the Joy Creator folder. */
    private fun chosenPlace(dest: SaveDest): Uri? = when (dest) {
        is SaveDest.Copy -> dest.uri
        is SaveDest.Png -> dest.uri.takeIf { it.scheme == "content" || stagedExport(dest) != null }
        is SaveDest.BoardExport -> dest.uri
        else -> null
    }

    /** The app was closed while the save screen was up: what was to be exported is gone, and so must the empty file be. */
    private fun interruptedExport(uri: Uri) {
        toast("That export was interrupted; choose the board again")
        if (uri.scheme == "content" && !android.provider.DocumentsContract.isTreeUri(uri))
            fileIo.execute { cc.joycreator.joybrush.android.board.ExportNote.removeEmpty(contentResolver, uri) }
    }

    private fun requestExport(dest: SaveDest) {
        chosenPlace(dest)?.let(exportNote::begin)   // at once, not behind the save that leaving for the save screen started
        exportsOwed++
        backWatch.sync()
        saves.request(SaveReason.EXPLICIT, dest)
    }

    private fun exportFinished(dest: SaveDest, problem: String?) {
        // One bound for the folder is over once it is filed there ([exported]).
        if (problem != null || stagedExport(dest) == null) chosenPlace(dest)?.let { place -> fileIo.execute { exportNote.end(place) } }
        exportsOwed--
        backWatch.sync()
        if (exportsOwed > 0 || !leaveAfterExport) return
        leaveAfterExport = false
        // Stay when it failed (the words are read here) and when the picture is on its way to another screen.
        val going = dest is SaveDest.BoardHandoff || dest is SaveDest.Png && (dest.target.toShare || dest.target.toStudio || dest.target.toPart)
        if (problem == null && !going) ui.postDelayed(leaveNow, LEAVE_AFTER_EXPORT_MS)
    }

    private fun beginSave(dest: SaveDest, finished: (String?) -> Unit) {
        if (destroyed) {
            if (dest is SaveDest.Open) dest.selection.close()
            finished("the drawing screen has closed")
            return
        }
        // The bench screen's drawing is a disposable test: never saved, and no "autosave did not work" toast for it.
        if (dest is SaveDest.Working && benchMode) { finished(null); return }
        // Another screen opened this drawing after this one (two screens on one file): that one holds the newer picture
        // and saves it. This one's older picture must not go over it (lost work, bug hunt 2026-11-15).
        if (dest is SaveDest.Working && workingPath()?.let { WorkingFileOwners.takenOver(it, this) } == true) {
            android.util.Log.w("JoyBrushSave", "working save skipped: a newer screen has this drawing")
            finished(null)
            return
        }
        if (dest is SaveDest.Working && !workingSaveAllowed) {
            finished("the previous drawing needs recovery before autosave can replace it")
            return
        }
        if (dest is SaveDest.Working) strokeSaveClock.attempted(android.os.SystemClock.elapsedRealtime())
        val file = if (dest is SaveDest.Working) workingFile() else null
        val workingHandoff = file?.let { workingSaves.begin(it.absoluteFile.normalize().path) }
        if (dest is SaveDest.Open) {
            replacingDrawing = true
            overlaysView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        // Read on the UI thread, before the snapshot: only a save that started at this count and
        // found the count unchanged when it finished has written everything, so a stroke made while
        // it was writing is still counted and still waiting for its own autosave.
        val from = changes
        var answered = false
        lateinit var watchdog: Runnable
        val answer: (String?) -> Unit = { said ->
            if (!answered) {
                val idle = dest is SaveDest.Working && workingSaveNotice.nothingOwed(said, from, file?.exists() == true)
                if (idle) android.util.Log.i("JoyBrushSave", "autosave ran out of time with nothing unsaved")
                val problem = if (idle) null else said
                answered = true
                ui.removeCallbacks(watchdog)
                if (dest is SaveDest.Working) workingSparseInFlight = false
                workingHandoff?.complete(problem)
                if (dest is SaveDest.Open) {
                    dest.selection.close()
                    replacingDrawing = false
                    overlaysView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                }
                if (problem != null && dest is SaveDest.Working) android.util.Log.w("JoyBrushSave", "autosave failed: $problem")
                if (problem != null && !destroyed) {
                    savedFromReserve = false
                    val words =
                        when (dest) {
                            is SaveDest.Copy -> "Couldn't save the copy. Your drawing is safe. $problem"
                            is SaveDest.Open -> "Couldn't open the drawing. Your previous drawing was kept. $problem"
                            is SaveDest.Png -> if (dest.nothing) null else "Couldn't export. Your drawing is safe. $problem"
                            is SaveDest.BoardExport -> "Couldn't export the board. Your drawing is safe. $problem"
                            is SaveDest.BoardHandoff -> "Couldn't open the board. $problem"
                            is SaveDest.Working -> workingSaveNotice.failed(problem, android.os.SystemClock.elapsedRealtime())
                        }
                    if (words != null) toast(words)
                    if (dest is SaveDest.Working) {
                        backWatch.sync()
                        if (leaveWhenSaved) { leaveWhenSaved = false; leave() }   // it failed: ask
                    }
                    if (dest is SaveDest.Png && (dest.target.toStudio || dest.target.toPart)) dest.uri.path?.let { File(it).parentFile?.deleteRecursively() }
                    if (dest is SaveDest.Png && dest.target.toStudio) {
                        if (dest.nothing) { goingToStudio = false; ui.post(leaveNow) } else refusedByStudio()
                    }
                    stagedExport(dest)?.let { cc.joycreator.joybrush.android.board.FolderExport.discard(it) }
                    // A working save that failed is still owed: ask again after the usual quiet.
                    if (dest is SaveDest.Working) {
                        ui.removeCallbacks(idleSave)
                        ui.postDelayed(idleSave, AUTOSAVE_AFTER_MS)
                    }
                } else if (problem == null && dest is SaveDest.Copy && !destroyed) {
                    // A COPY never touches the working file, so it says nothing about whether the
                    // working file is up to date: `changes` is left exactly as it was.
                    copiedAt = from
                    toast("Copy saved")
                } else if (problem == null && dest is SaveDest.Png && (!destroyed || stagedExport(dest) != null)) {
                    if (dest.target.toPart) {
                        sendPictureToPart(dest.uri)
                        if (dest.warnings.isNotEmpty()) toast(dest.warnings.joinToString(". "))
                    }
                    else if (dest.target.toStudio) {
                        sendPictureToStudio(dest.uri)
                        if (dest.warnings.isNotEmpty()) toast(dest.warnings.joinToString(". "))
                    }
                    else if (dest.target.toShare) {
                        sharePicture(dest.uri)
                        if (dest.warnings.isNotEmpty()) toast(dest.warnings.joinToString(". "))
                    }
                    else exported(dest, if (dest.target.svg) "Vector file exported" else if (dest.target.psd) "Photoshop file exported" else if (dest.target.layered) "Layered file exported" else "Picture exported", dest.warnings)
                } else if (problem == null && dest is SaveDest.BoardExport && (!destroyed || stagedExport(dest) != null)) {
                    val saved=if(dest.target.folder) "Board files exported into a new folder" else "Board exported"
                    exported(dest, saved, dest.warnings)
                } else if(problem == null && dest is SaveDest.BoardHandoff) {
                    val bundle=dest.bundle
                    if(!destroyed && bundle != null) {
                        val toStudio=dest.target.format == cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.STUDIO
                        val go=Intent().setClassName(packageName,"com.fadcam.ui.faditor.sprite.JoyBrushBoardImportActivity")
                            .putExtra("joybrush_board_bundle",bundle.absolutePath)
                            .putExtra("joybrush_board_studio",toStudio)
                            .putExtra(cc.joycreator.joybrush.android.handoff.StudioPaper.EXTRA_PICK, studioPaperPick())
                            .putExtra("joybrush_board_image",dest.image)
                        // FX-1: Joybot carries the board to Studio or SpriteLab. The show needs a picture of this screen as it
                        // is; the board is already saved, and the picture never holds the hand-off up (RoomShot waits 0.3 s at most).
                        if(cc.joycreator.joybrush.android.handoff.RoomShot.wanted(this))
                            cc.joycreator.joybrush.android.handoff.RoomShot.capture(this,canvas,joybotBtn) {
                                if(destroyed) bundle.deleteRecursively() else { startActivity(go); overridePendingTransition(0,0) }
                            }
                        else startActivity(go)
                        if(dest.warnings.isNotEmpty()) toast(dest.warnings.joinToString(". "))
                    }
                    else bundle?.deleteRecursively()
                } else if (problem == null && dest is SaveDest.Working) {
                    strokeSaveClock.saved(android.os.SystemClock.elapsedRealtime())
                    if (changes == from) changes = 0
                    copiedAt = -1
                    val said = workingSaveNotice.saved(cc.joycreator.joybrush.androidkit.io.JbArchive.nearlyFull)
                    if (savedFromReserve) {
                        savedFromReserve = false
                        toast("Your phone is full. Your drawing is saved, in room Joy Creator had kept aside. Free some space soon.")
                    } else said?.let { toast(it) }
                    file?.let { drawing -> fileIo.execute { cc.joycreator.joybrush.androidkit.io.SpaceReserve.keep(drawing) } }
                    backWatch.sync()
                    // Marks made while it was being written are saved too before the screen goes.
                    if (leaveWhenSaved) { leaveWhenSaved = false; if (changes == 0) finish() else leave() }
                }
                finished(problem)
                pauseViewIfDrained()
            }
        }
        watchdog = Runnable { answer(WorkingSaveNotice.TOO_SLOW) }
        ui.postDelayed(watchdog, SNAPSHOT_TIMEOUT_MS)

        if (dest is SaveDest.Working && file == null) {
            answer("this device has nowhere to keep a working drawing")
            return
        }
        // The working save while the person is here reads back only the tiles that changed since this screen's last
        // save (the pen waited 0.45 s for a full page to be read on the Note 9). The first such save finds nothing
        // remembered and reads everything; leaving reads everything; and this one reads everything again if the file
        // cannot stand in for what was not read.
        val leaving = viewPausePending
        val going = isFinishing
        // L4: what the screen shows now, in drawing pixels, so the Library picture is the view the person left (ThumbFrame).
        val shownView = cc.joycreator.joybrush.android.library.ThumbFrame.shownRect(canvas.view, canvas.width, canvas.height)
        // JBX-36 S3: leaving reads only what changed too (switch sparseLeave), and the thumbnail is made from the file.
        val sparse = dest is SaveDest.Working && (!viewPausePending || cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.sparseLeave) &&
            cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.on && cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.rereadChangedOnly
        lateinit var take: (Boolean) -> Unit
        take = { whole -> try {
            val onContents: (cc.joycreator.joybrush.androidkit.io.SparseContents) -> Unit = onContents@{ given ->
            val contents = given.contents
            // A timed-out readback may arrive after another request has started. It owns no write.
            if (answered) return@onContents
            ui.removeCallbacks(watchdog)
            // The GL thread has done its part. Nothing else is waiting for it, so it can rest now.
            pauseViewIfDrained()
            fileIo.execute {
                var needsWhole = false
                val problem = try {
                    when (dest) {
                        // LOB-blank: a new drawing nobody touched is never written, and leaving it takes it off the list. A
                        // drawing that has a file is always saved as before.
                        is SaveDest.Working -> if (!touched && !benchMode && benchLifeFile == null && given.whole &&
                            !file!!.exists() && cc.joycreator.joybrush.android.library.DrawingLibrary.isBlank(contents)) {
                            val off = going && cc.joycreator.joybrush.android.library.DrawingLibrary.dropUntouched(this, file.name)
                            android.util.Log.i("JoyBrushSave", "nothing was done to this new drawing: not saved${if (off) ", and off the list" else ""}")
                        } else {
                            // Only what changed since this screen's last save of this file is compressed again; the rest
                            // is carried from the file as it lies (JbArchive.saveCarrying: a full page of oil took 9 s to
                            // write when all of it was compressed every time, Note 9 2026-11-15). The memo belongs to
                            // this one save thread; a file it does not remember is simply written whole.
                            val began = android.os.SystemClock.elapsedRealtime()
                            // JB-newerfile: what lies there is not what this screen opened or last saved (another device's, by a
                            // sync). From a newer app, it is not written over.
                            if (savedStamp != stampOf(file!!) && JbArchive.isNewer(file)) throw cc.joycreator.joybrush.androidkit.io.JbArchiveNewer()
                            writeIntoReserveIfFull(file) {
                                if (cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.on) workingSaveMemo = JbArchive.saveCarrying(file, given, workingSaveMemo)
                                else { workingSaveMemo = null; JbArchive.save(file, contents) }
                            }
                            if (!given.whole) android.util.Log.i("JoyBrushSave", "working save read only what changed: ${canvas.lastSparseReport}")
                            // One line a save, for whoever reads the log after a slow or odd one: what it carried and how long it took.
                            android.util.Log.i("JoyBrushSave", "working save: ${workingSaveMemo?.carried ?: 0} entries carried, ${workingSaveMemo?.fresh ?: -1} compressed, " +
                                "${file.length() shr 10} KB in ${android.os.SystemClock.elapsedRealtime() - began} ms")
                            val saved = android.os.SystemClock.elapsedRealtime()
                            cc.joycreator.joybrush.androidkit.io.DrawingVersions.keepOthers(file, savedStamp)?.let {
                                android.util.Log.i("JoyBrushSave", "what lay there was not this screen's: kept as an earlier version")
                                ui.post { if (!destroyed && canvas.strokeInProgress) afterStroke += { sayOthersKept() } else sayOthersKept() } }
                            savedStamp = stampOf(file)
                            recovery.rememberWorking(file)
                            val version = if (benchLifeFile == null) cc.joycreator.joybrush.androidkit.io.DrawingVersions.keep(file) else null
                            val kept = android.os.SystemClock.elapsedRealtime()
                            // Thumbnail and the Joy Creator folder copy; never fails the save.
                            if (benchLifeFile == null) cc.joycreator.joybrush.android.library.DrawingLibrary.onSaved(this, file, contents,
                                whole = given.whole && !given.streamed, leaving = leaving, view = shownView, pictures = pictureIo) {
                                // The version kept above was given the picture from before this save, or none.
                                version?.let { cc.joycreator.joybrush.androidkit.io.DrawingVersions.keepPicture(file, it) }
                            }
                            // Codex audit round 4, JB-SAVE-IO: each part of the save timed on its own (the folder copy runs on its
                            // own thread afterwards and logs under JoyBrushLibrary).
                            android.util.Log.i("JoyBrushSave", "save parts: working file ${saved - began} ms, kept for a restore (${recovery.lastKept}) in ${kept - saved} ms " +
                                "(${file.length() shr 10} KB file), list ${android.os.SystemClock.elapsedRealtime() - kept} ms")
                        }
                        is SaveDest.Copy -> writeCopy(dest.uri, contents)
                        is SaveDest.Open -> DrawingHistory.preserve(historyDirectory(), contents).let { kept ->
                            workingFile()?.let { cc.joycreator.joybrush.androidkit.io.DrawingVersions.keepPicture(it, kept) }
                        }
                        is SaveDest.Png -> {
                            // Encode and validate completely before touching the chosen destination.
                            // Warnings (a paper that would not load, layers the layered file left out) now
                            // reach the person, and the write is checked for arriving whole
                            // (EXPORT-FORMATS audit 11-24).
                            val warned = ArrayList<String>()
                            val remove: () -> Boolean = { runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, dest.uri) }.getOrDefault(false) }
                            // A refusal (nothing drawn, the drawing changed) removes the empty file the save screen made.
                            // One the person already had there and chose to write over is not empty, and stays as it was.
                            val removeEmpty: () -> Boolean = { dest.uri.scheme == "content" &&
                                cc.joycreator.joybrush.android.board.ExportNote.isEmpty(contentResolver, dest.uri) && remove() }
                            fun open(length: Long): () -> java.io.OutputStream? =
                                { contentResolver.openOutputStream(dest.uri, "wt")?.also { exportNote.writing(dest.uri, length) } }
                            val writtenSize = { contentResolver.openFileDescriptor(dest.uri, "r")?.use { it.statSize }?.takeIf { it >= 0L } }
                            // A layered file holds every layer: it is built in a file of its own, never in memory (INT-psd-mem).
                            val part = if (dest.target.layered) cc.joycreator.joybrush.android.board.FolderExport.stage(cacheDir, "layers.part") else null
                            try {
                                val bytes = cc.joycreator.joybrush.android.board.ExportWrite.orRemove(removeEmpty) {
                                    if (contents.doc.id != dest.target.documentId) throw JbArchiveException("the drawing changed; choose the board to export again")
                                    if (part == null) exportBytes(contents, dest.target, { dest.nothing = true }) { warned.add(it) }
                                    else { part.outputStream().buffered().use { writeLayered(it, contents, dest.target, part.parentFile) { w -> warned.add(w) } }; null }
                                }
                                if (bytes != null) cc.joycreator.joybrush.android.board.ExportWrite.write(bytes, open(bytes.size.toLong()), writtenSize, remove, exportNote.before(dest.uri))
                                else cc.joycreator.joybrush.android.board.ExportWrite.write(part!!, open(part.length()), writtenSize, remove, exportNote.before(dest.uri))
                            } finally { part?.let { cc.joycreator.joybrush.android.board.FolderExport.discard(it) } }
                            if (dest.target.paperTwin) dest.uri.path?.let { p ->
                                File(p.removeSuffix(".png") + cc.joycreator.joybrush.android.handoff.StudioPaper.ON_PAPER)
                                    .writeBytes(exportBytes(contents, dest.target.copy(includePaper = true)) { })
                            }
                            dest.warnings = warned
                        }
                        is SaveDest.BoardExport -> dest.warnings = cc.joycreator.joybrush.android.board.BoardExportCoordinator.write(
                            contentResolver,dest.uri,cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(contents),dest.target,cacheDir,
                            tweenTiles = tweenTilesFor(contents, dest.target.boardId),
                            sceneTweenTiles = if (dest.target.scene) sceneTweenTilesFor(contents) else null, note = exportNote)
                        is SaveDest.BoardHandoff -> {
                            val shown = cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(contents)
                            val warned = linkedSetOf<String>()
                            val tweens = tweenTilesFor(contents, dest.target.boardId)?.let { cc.joycreator.joybrush.androidkit.io.TweenExportRenderer(it) { w -> warned.add(w) } }
                            // For Studio, a new place for it: see-through, and the same again on its paper beside it.
                            val twin = dest.target.format == cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.STUDIO &&
                                studioReturn == null && !contents.doc.paper.screenTransparent
                            val sheet = dest.target.copy(format=if(dest.image) cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.PNG
                                else cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.SPRITE_SHEET,
                                includePaper = !twin && dest.target.includePaper)
                            val prepared=cc.joycreator.joybrush.androidkit.io.BoardExport.stage(shown, sheet, cacheDir, tweenRenderer = tweens)
                            if (twin) cc.joycreator.joybrush.androidkit.io.BoardExport.stage(shown, sheet.copy(includePaper = true), cacheDir,
                                tweenRenderer = tweens).use { on ->
                                val png = on.files.first { it.file.name.endsWith(".png") }.file
                                png.copyTo(File(prepared.directory, png.name.removeSuffix(".png") + cc.joycreator.joybrush.android.handoff.StudioPaper.ON_PAPER))
                            }
                            dest.bundle=prepared.directory; dest.warnings=warned.toList()
                        }
                    }
                    null
                } catch (e: cc.joycreator.joybrush.androidkit.io.JbArchiveNeedsBytes) {
                    needsWhole = true
                    e.message ?: "the file could not stand in for the tiles that were not read"
                } catch (_: OutOfMemoryError) {
                    "this device has too little memory to finish saving or exporting the drawing"
                } catch (e: Exception) {
                    e.message ?: e.javaClass.simpleName
                }
                runOnUiThread {
                    // Nothing was written and the file is as it was (JbArchive.saveCarrying): the whole drawing is read
                    // and saved, once. A screen that left meanwhile answers from the picture kept at its pause.
                    if (needsWhole && !whole && !answered) {
                        android.util.Log.i("JoyBrushSave", "working save: $problem; reading the whole drawing")
                        ui.postDelayed(watchdog, SNAPSHOT_TIMEOUT_MS)
                        take(true)
                        return@runOnUiThread
                    }
                    if (dest is SaveDest.Open && problem == null && !destroyed && !answered) {
                        // Replacement only follows a successful durable write of the old drawing.
                        // A separate executor task releases this snapshot's pixel arrays BEFORE
                        // decoding the selection. Holding both exceeds the Note 9's 512 MiB heap.
                        fileIo.execute {
                            var readProblem: String? = null
                            val selected = try { dest.selection.read() }
                                catch (_: OutOfMemoryError) {
                                    readProblem = "this device has too little memory for that drawing"
                                    null
                                } catch (e: Exception) {
                                    readProblem = e.message ?: "the selected file could not be read"
                                    null
                                }
                            ui.post {
                                if (answered) return@post
                                if (destroyed || selected == null) {
                                    answer(readProblem ?: "the drawing screen has closed")
                                    return@post
                                }
                                ui.postDelayed(watchdog, 30_000L)
                                loadWatch = watchdog
                                showContents(selected) { loaded ->
                                    loadWatch = null
                                    if (loaded) {
                                        changes = 1
                                        saves.request(SaveReason.IDLE, SaveDest.Working)
                                    }
                                    answer(if (loaded) null else "the selected drawing could not be shown")
                                }
                            }
                        }
                    } else answer(problem)
                }
            }
        // Keep failure bound to this save, even if the GL response arrives after its timeout.
        // A wash still wet stays wet through a save made while the person is here (the autosave, a copy, an export); it is
        // set for good only when the screen is leaving or the drawing is being replaced (the graphics may not come back).
            }
            val failed: (String) -> Unit = { why -> answer("Could not read the drawing: $why") }
            val keepWet = !viewPausePending && dest !is SaveDest.Open && dest !is SaveDest.BoardHandoff
            // Leaving never streams: every tile it needs is read before the screen stops drawing (frames end with the surface).
            if (sparse) { workingSparseInFlight = true; canvas.snapshotSparse(onContents, failed, keepWet, readAll = whole, mayStream = !leaving) }
            // Leaving: everything is read (the thumbnail needs it), with each tile's fingerprint, so the file still
            // stands in for what did not change when it is known only from having been opened (JbArchive.memoOf).
            else if (dest is SaveDest.Working && cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.on && cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.rereadChangedOnly)
                canvas.snapshotSparse(onContents, failed, keepWet, readAll = true)
            // An export draws the picture and nothing else: the paint state under it is not read back for it.
            else if (dest is SaveDest.Png || dest is SaveDest.BoardExport || dest is SaveDest.BoardHandoff)
                canvas.snapshotPicture({ onContents(cc.joycreator.joybrush.androidkit.io.SparseContents(it)) }, failed, keepWet)
            else canvas.snapshot({ onContents(cc.joycreator.joybrush.androidkit.io.SparseContents(it)) }, failed, keepWet)
        } catch (_: OutOfMemoryError) {
            answer("this device has too little memory to read the drawing for saving")
        } catch (e: Exception) {
            answer(e.message ?: "the drawing could not be read for saving")
        } }
        take(false)
    }

    /**
     * "Save a copy…": the archive is BUILT IN FULL in `cacheDir` first, through the same code path a
     * normal save uses, and only a complete archive is ever streamed to the chosen place (R11). A
     * SAF `Uri` cannot be made atomic — there is no rename — so this does not make the final copy
     * atomic, but a drawing that cannot be written is refused *before* the chosen file is opened at
     * all, and this can never touch the working file. Runs on the writer thread.
     */
    private fun writeCopy(uri: Uri, contents: JbContents) {
        val temp = File(cacheDir, COPY_TEMP)
        try {
            JbArchive.save(temp, contents)
            val length = temp.length()
            // A copy saved over an older one: the older one stays until the new one is all there.
            cc.joycreator.joybrush.android.board.ExportWrite.write(temp,
                { contentResolver.openOutputStream(uri, "wt")?.also { exportNote.writing(uri, length) } },
                { cc.joycreator.joybrush.android.board.ExportNote.sizeOf(contentResolver, uri) },
                { removeCutOff(uri); true }, exportNote.before(uri))
        } finally {
            // Whatever happened, the temporary is not left lying around: it is a whole drawing
            // sitting in a cache directory, and the next copy would overwrite it anyway.
            temp.delete()
        }
    }

    private fun removeCutOff(uri: Uri) {
        val gone = try { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) } catch (_: Exception) { false }
        if (!gone) try { contentResolver.delete(uri, null, null) } catch (_: Exception) { }
    }

    /**
     * Pauses the GL thread once the screen is leaving AND no save is waiting for it. Pausing after
     * the first snapshot regardless would strand a second one: a GLSurfaceView holds an event queued
     * before a pause until the next resume, and after a force-stop there is no next resume.
     */
    private fun pauseViewIfDrained() {
        if (viewPausePending && saves.pending == 0) pauseViewNow()
    }

    private fun finishPauseSaveIfDrained() {
        if (!saves.busy && saves.pending == 0 && ::canvas.isInitialized) canvas.dropPausePicture()
        pauseSaveHandoff.queueAdvanced(null, !saves.busy && saves.pending == 0)
    }

    /**
     * Puts the working file back on the canvas at startup, if there is one and if this screen can
     * show all of it. Read on the writer thread; nothing touches the canvas until it has answered.
     */
    private fun restoreWorkingFile() {
        val file = workingFile()
        if (file == null) { startupFailed(null, "this device has nowhere to keep a working drawing"); return }
        restoreSaveWait = workingSaves.whenSettled(file.absoluteFile.normalize().path) { problem ->
            // Never wait inside fileIo: the outgoing snapshot still needs to queue its write there.
            ui.post {
                restoreSaveWait = null
                if (destroyed) return@post
                // The last save of this drawing did not finish, so the file holds an earlier one. It is never opened
                // without saying so: the person chooses to open what was saved.
                // Nor can it be opened when a newer app's save lies there, which then is what the person needs to hear.
                if (problem == null) readWorkingFile(file)
                // (Asked right here, only after a save that failed: until it is known the canvas must not seem to be loading.)
                else startupFailed(file, "the previous save failed: $problem", lastSaveFailed = true, newer = JbArchive.isNewer(file))
            }
        }
    }

    /**
     * The working file as this screen opened it or last saved it (the file thread's own). Size and date alone took
     * another app's file for this one's when both were written in the same second.
     */
    private var savedStamp: String? = null
    private fun stampOf(file: File) = cc.joycreator.joybrush.androidkit.io.DrawingRecovery.mark(file)

    /** Startup did not put the drawing on the canvas. Leaves the file alone and asks the person; see [drawingUnopened]. */
    private fun startupFailed(file: File?, detail: String?, lastSaveFailed: Boolean = false, newer: Boolean = false) {
        // The reason is for the log. On the screen it would be a technical sentence nobody can act on.
        android.util.Log.w("JoyBrush", "the drawing was not opened: $detail")
        finishStartup(false)
        if (destroyed || benchMode || benchLifeFile != null) return
        showDrawingDidNotOpen(file, lastSaveFailed, newer)
    }

    private fun showDrawingDidNotOpen(file: File?, lastSaveFailed: Boolean, newer: Boolean) {
        drawingUnopened = true
        if (isFinishing) return
        unopenedDialog?.dismiss()
        // A file that would not open: the pop-up kit's file-error kind (Joybot checking the errors).
        val dialog = cc.joycreator.joybrush.android.chrome.JbPopups.ask(this, cc.joycreator.joybrush.android.chrome.JbAsk.Kind.ERROR_FILE)
            .title(if (newer) "Made with a newer Joy Creator" else if (lastSaveFailed) "The last save didn't finish" else "This drawing didn't open")
            .message(
                if (newer) cc.joycreator.joybrush.androidkit.io.ArchivePlain.NEWER
                else if (lastSaveFailed) "Your drawing is safe as it was last saved, but the newest marks may be missing."
                else "Your saved drawing is safe and hasn't been changed. Nothing can be drawn here until it opens, " +
                    "because it couldn't be saved.")
            .cancelable(false)
            .negative(cc.joycreator.joybrush.android.R.string.jb_btn_close) { finish() }
        if (file != null && !newer) {   // (this app will not open a newer one however often it tries)
            dialog.positive(if (lastSaveFailed) "Open saved drawing" else "Try again") {
                unopenedDialog = null
                drawingUnopened = false
                loadingDrawing = true
                // Straight to the file: the wait for the earlier screen's save has already answered.
                readWorkingFile(file)
            }
        }
        dialog.neutral(getText(cc.joycreator.joybrush.android.R.string.jb_btn_new_drawing)) {
            // A fresh file of its own, so what is drawn next is saved and the one that didn't open is untouched.
            val fresh = cc.joycreator.joybrush.android.library.DrawingLibrary.create(this)
            if (fresh != null) startActivity(cc.joycreator.joybrush.android.library.DrawingLibrary.openIntent(this, fresh))
            finish()
        }
        unopenedDialog = try { dialog.show() } catch (e: RuntimeException) {
            // No window to show it in (the screen is on its way out). The canvas stays closed to strokes either way.
            android.util.Log.w("JoyBrush", "could not ask about the unopened drawing", e)
            try { toast("This drawing didn't open. Your saved drawing is safe. Close JoyBrush and open it again.") }
            catch (_: RuntimeException) { }
            null
        }
    }

    private fun readWorkingFile(file: File) {
        fileIo.execute {
            val before = stampOf(file)
            val read = try {
                DrawingHistory.readWorking(file).also {
                    if (it != null && !it.recoveredBackup && stampOf(file) == before) savedStamp = before
                    if (it != null) recovery.rememberWorking(it.from)
                    // The next two saves would write over a newer file that only would not open this time: set it aside.
                    if (it != null && !benchMode) cc.joycreator.joybrush.androidkit.io.DrawingVersions.keep(
                        file, if (it.recoveredBackup) 0L else cc.joycreator.joybrush.androidkit.io.DrawingVersions.GAP_MS)
                }
            } catch (e: Throwable) {
                // THROWABLE, not Exception. A working file too large for the heap raises
                // OutOfMemoryError, which is an Error: it sailed past this catch, escaped
                // DrawingHistory.readWorking's own catch, and killed the process from a background
                // thread, so the owner got a crash loop instead of the sentence below. A failed
                // restore must never take the app down — the drawing on disk is left untouched and
                // the screen opens empty, which is recoverable; a dead process is not.
                ui.post { startupFailed(file, e.message ?: e.javaClass.simpleName, newer = e is cc.joycreator.joybrush.androidkit.io.JbArchiveNewer) }
                return@execute
            }
            ui.post {
                if (destroyed) { finishStartup(false); return@post }
                if (read == null) finishStartup(true)
                else showContents(read.contents, keepRecoveryCopy = false) { loaded ->
                    // The drawing on the canvas is this file's: its first save can take what does not change from the
                    // file, like every later one (JbArchive.memoOf). Not when it came from the backup beside it.
                    val prints = canvas.takeLoadedPrints()
                    if (loaded && !read.recoveredBackup && prints != null && workingSaveMemo == null) fileIo.execute {
                        val began = android.os.SystemClock.elapsedRealtime()
                        val memo = try { JbArchive.memoOf(file, prints.tilePrints, prints.mediaPrints) } catch (e: Throwable) { null }
                        if (memo != null && workingSaveMemo == null) workingSaveMemo = memo
                        android.util.Log.i("JoyBrushSave", "opened drawing: ${if (memo != null) "${prints.tilePrints.size + prints.mediaPrints.size} tiles tied to the file" else "the file could not be tied to the canvas"} in ${android.os.SystemClock.elapsedRealtime() - began} ms")
                    }
                    if (loaded && read.recoveredBackup) toast(
                        if (read.fromVersion) "Your drawing's file could not be read, so its newest earlier version was opened"
                        else "Recovered your drawing from its backup")
                    if (loaded) finishStartup(true) else startupFailed(file, "the drawing could not be shown")
                }
            }
        }
    }

    /** This screen's working file as [WorkingFileOwners] names it, or null when the phone has nowhere to keep one. */
    private fun workingPath(): String? = workingFile()?.absoluteFile?.normalize()?.path

    private fun finishStartup(loaded: Boolean) {
        if (intent?.extras?.keySet().orEmpty().any { it != cc.joycreator.joybrush.android.library.DrawingLibrary.EXTRA_DRAWING }) touched = true
        workingSaveAllowed = loaded
        if (loaded) workingPath()?.let { WorkingFileOwners.claim(it, this) }
        if (loaded) ui.post { if (!destroyed) applyLaunchPreset() }
        // JBX-14: the Library's name for this drawing (renames happen there) goes into the file at the next save.
        if (loaded) workingFile()?.let { f ->
            fileIo.execute {
                val name = try { cc.joycreator.joybrush.android.library.DrawingLibrary.list(this).firstOrNull { it.file == f.name }?.name } catch (_: Exception) { null }
                android.util.Log.i("JoyBrushName", "library name for ${f.name}: $name")
                if (name != null) ui.post { if (!destroyed) canvas.setDocumentName(name) }
            }
        }
        loadingDrawing = false
        if (owedToStudio) backWatch.sync()   // painted before the screen was built anew
        startLineAllowed()
        askStartLine()
        strokeSaveClock.reset(android.os.SystemClock.elapsedRealtime())
        saves.drain()
        if (benchLifeFile != null) benchLifeStarted(loaded)
        if (loaded) ui.post { if (!destroyed) { fitBigPage(); putViewBack(); android.util.Log.i("JoyBrushPage", "page ${canvas.pageWidth}x${canvas.pageHeight} zoom ${canvas.view.zoom} at ${canvas.view.panX},${canvas.view.panY}"); debugImport()
            // Something the last screen had to say about the drawing it opened here (a damaged screen drawing).
            intent?.getStringExtra(EXTRA_OPEN_NOTE)?.let { intent.removeExtra(EXTRA_OPEN_NOTE); toast(it) } } }
    }

    private var keptView: FloatArray? = null
    private var keptViewOf: String? = null

    private fun putViewBack() {
        val place = keptView ?: return
        val same = keptViewOf == workingPath()
        keptView = null; keptViewOf = null
        if (!same || place.size != 4) return
        canvas.view.let { it.zoom = place[0]; it.rotation = place[1]; it.panX = place[2]; it.panY = place[3] }
        canvas.requestRender()
    }

    /**
     * EVD-a / EVD-d: a page bigger than the screen (a drawing made from a photo, an A4 page) opens fitted to the screen,
     * not at full size from its top-left corner, where only a corner of the photo showed. Only an untouched view moves.
     * W1-P027: so does a page much smaller than the screen; it sat in the corner, half under the top bar ([PageFit]).
     */
    private fun fitBigPage() {
        val w = canvas.width; val h = canvas.height
        val at = cc.joycreator.joybrush.android.library.ScreenDrawingImport.EXTRA_LOOK_AT
        intent?.getIntArrayExtra(at)?.takeIf { it.size == 4 }?.let { p ->
            intent.removeExtra(at)
            cc.joycreator.joybrush.android.picture.PageFit.goTo(canvas.view, p[0], p[1], p[2], p[3], w, h)
            canvas.requestRender()
            canvas.onViewMoved?.invoke()
            return
        }
        val v = canvas.view
        if (v.zoom != 1f || v.panX != 0f || v.panY != 0f || v.rotation != 0f) return
        val p = canvas.pageRect
        if (cc.joycreator.joybrush.android.picture.PageFit.open(v, p.x, p.y, p.w, p.h, w, h)) fitPage(w, h)
        else if (v.panX != 0f || v.panY != 0f) { canvas.requestRender(); canvas.onViewMoved?.invoke() }
    }

    /** JBO-6: how the last fit left the view; while nobody has moved it, the phone turning fits the page again. */
    private var fittedView: cc.joycreator.joybrush.android.picture.PageFit.Held? = null

    private fun fitPageAgain() {
        val w = canvas.width; val h = canvas.height; val v = canvas.view
        if (w <= 0 || h <= 0 || canvas.pageWidth <= 0 || destroyed) return
        if (cc.joycreator.joybrush.android.picture.PageFit.again(fittedView, v.zoom, v.panX, v.panY, v.rotation)) fitPage(w, h)
    }

    /** DAY-1: where the page was before it was last shown whole, for the way back. */
    private var beforeWhole: FloatArray? = null

    private fun wholePageShows(): Boolean {
        val v = canvas.view; val f = fittedView ?: return false
        return cc.joycreator.joybrush.android.picture.PageFit.again(f, v.zoom, v.panX, v.panY, v.rotation)
    }

    private fun showWholePage() {
        if (canvas.width <= 0 || canvas.height <= 0 || canvas.pageWidth <= 0 || destroyed) return
        val v = canvas.view
        beforeWhole = floatArrayOf(v.zoom, v.panX, v.panY, v.rotation)
        fitPage(canvas.width, canvas.height)
    }

    /** Back to where [showWholePage] found it; false when there is nowhere to go back to. */
    private fun wholePageBack(): Boolean {
        val b = beforeWhole ?: return false
        beforeWhole = null
        canvas.view.apply { zoom = b[0]; panX = b[1]; panY = b[2]; rotation = b[3] }
        canvas.requestRender(); canvas.onViewMoved?.invoke()
        return true
    }

    /** DAY-4: the page a little smaller than the screen with its edges to drag. Nothing is cut away: pulled out again, it is there. */
    private fun cropPage() {
        popovers.close()
        if (refuseWhileLocked()) return
        val boards = boardController ?: return
        boards.cropPage(canvas.pageBoardId) { free ->
            val p = canvas.pageRect; val mx = p.w * 0.18f; val my = p.h * 0.18f
            canvas.view.fit(p.x - mx, p.y - my, p.x + p.w + mx, p.y + p.h + my, canvas.width, canvas.height)
            canvas.requestRender(); canvas.onViewMoved?.invoke()
            if (!free) selectUi.say("The page is locked. Tap its lock to crop it.")
            else {
                // Its Done is the way out, so it stays as long as the page's frame does (a note goes after a few seconds).
                val words = "Drag an edge to crop, or tap the numbers. What is cut stays, hidden."
                val done = { boards.select(null); showWholePage() }
                if (!cc.joycreator.joybrush.android.chrome.JbPopups.installed()) selectUi.say(words, "Done", done)
                else cc.joycreator.joybrush.android.chrome.JbPopups.noteWhile(this, words, "Done", liftDp = 40f,
                    goesOn = { !destroyed && boards.selectedBoardId == canvas.pageBoardId }, onAction = done)
            }
        }
    }

    private fun fitPage(w: Int, h: Int) {
        val v = canvas.view
        canvas.pageRect.let { p -> v.fit(p.x.toFloat(), p.y.toFloat(), (p.x + p.w).toFloat(), (p.y + p.h).toFloat(), w, h) }
        fittedView = cc.joycreator.joybrush.android.picture.PageFit.Held(v.zoom, v.panX, v.panY)
        canvas.requestRender()
        canvas.onViewMoved?.invoke()
    }

    /**
     * Debug builds only: `jb_test_import` names pictures (comma-separated) in the app's external files folder, brought in
     * through [importPictures] exactly as the picker's answer is, so a phone or emulator test needs no system picker.
     */
    private fun debugImport() {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val dir = getExternalFilesDir(null) ?: return
        // `jb_test_clip`: that picture put on the phone's clipboard as another app's copy is (a link), then Paste a picture.
        intent?.getStringExtra("jb_test_clip")?.takeIf { it.isNotBlank() }?.let { name ->
            intent.removeExtra("jb_test_clip")
            try {
                val copy = File(File(cacheDir, "jb-test-clip").apply { mkdirs() }, name)
                File(dir, name).copyTo(copy, overwrite = true)
                val link = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.provider", copy)
                (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newUri(contentResolver, "test picture", link))
                pastePictureFromClipboard()
            } catch (e: Exception) { android.util.Log.w("JoyBrushImport", "test clip not set", e) }
        }
        // `jb_test_brush_import`: a brush file in the same folder brought in as the brush drawer's Import… picker's answer
        // is (BIM-e's "Remove these N" and IMP-b checks on a phone, with no system picker).
        intent?.getStringExtra("jb_test_brush_import")?.takeIf { it.isNotBlank() }?.let { name ->
            intent.removeExtra("jb_test_brush_import")
            val f = File(dir, File(name).name)
            if (!f.isFile) android.util.Log.w("JoyBrushImport", "test brush file missing: $f")
            else brushImports.bringIn(androidx.core.content.FileProvider.getUriForFile(this, "$packageName.provider", f))
        }
        val names = intent?.getStringExtra("jb_test_import")?.takeIf { it.isNotBlank() } ?: return
        intent.removeExtra("jb_test_import")
        val files = names.split(',').map { File(dir, it.trim()) }
        files.filterNot { it.isFile }.forEach { android.util.Log.w("JoyBrushImport", "test picture missing: $it") }
        importPictures(files.filter { it.isFile }.map { Uri.fromFile(it) })
    }

    /** The lifecycle gate ([benchLifeFile]): a first start paints; a rebuilt screen says what it opened. */
    private fun benchLifeStarted(loaded: Boolean) {
        val tag = cc.joycreator.joybrush.android.bench.BenchRunner.TAG
        val spec = benchLifeSpec
        benchLifeSpec = null
        if (spec != null && loaded) {
            activeBench = cc.joycreator.joybrush.android.bench.BenchRunner(canvas, spec, boardController, life = { step ->
                when (step) {
                    "recreate" -> recreate()
                    "savenow" -> saves.request(SaveReason.IDLE, SaveDest.Working)
                    // Another screen of the app over this one: this one is paused and stopped as Android does it, saves,
                    // and its graphics go when `joybrush_test_recreate_context` is set. Back returns to it.
                    "cover" -> startActivity(Intent(this, cc.joycreator.joybrush.android.library.DrawingsActivity::class.java))
                }
            }) { finish() }.also { it.start() }
        } else if (!benchLifeReported) {
            benchLifeReported = true
            android.util.Log.i(tag, "life: the screen was built again; the drawing ${if (loaded) "opened" else "DID NOT OPEN"}")
            if (loaded) ui.postDelayed({ if (!destroyed) cc.joycreator.joybrush.android.bench.LifeDigest.log(canvas, "rebuilt") }, 2500)
        }
    }

    private fun historyDirectory(): File = cc.joycreator.joybrush.androidkit.io.DrawingVersions.directory(
        workingFile() ?: throw JbArchiveException("this device has no drawing folder"),
    )

    /** "Save a copy…": queued behind anything already running, never dropped (JB-2.15). */
    private fun saveCopyTo(uri: Uri) {
        requestExport(SaveDest.Copy(uri))
    }

    /** "Open…": the person picks a file, and it replaces whatever is on the canvas. */
    /**
     * "Open…" (JBX-16, launch triage): the chosen file comes in as a NEW drawing in the Library, named after the file,
     * and opens on a screen of its own. The drawing on the canvas now is saved as it closes and stays as it was, so
     * opening a file never costs anything. A file that is not a drawing is refused before anything is made.
     */
    private fun openFrom(uri: Uri) {
        if (cc.joycreator.joybrush.android.library.ScreenDrawings.installed() && isScreenDrawing(uri)) {
            // Named after the file as any other is; the recorder calls every one of them "project", so then its own name.
            openScreenDrawing(displayNameOf(uri)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() && it != "project" }) {
                contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException("the file could not be read") }
            return
        }
        fileIo.execute {
            val made = try { importAsNewDrawing(uri) } catch (e: Exception) {
                android.util.Log.w("JoyBrush", "Open: not brought in", e)
                ui.post { if (!destroyed) toast("That file isn't a drawing JoyBrush can open") }
                null
            }
            if (made != null) ui.post {
                if (destroyed) return@post
                startActivity(cc.joycreator.joybrush.android.library.DrawingLibrary.openIntent(this, made))
                finish()
            }
        }
    }

    /** The floating recorder's own file (`project.fadrec`), by its name. */
    private fun isScreenDrawing(uri: Uri): Boolean = displayNameOf(uri)?.endsWith(".fadrec", ignoreCase = true) == true

    /** The screen drawings on this phone, newest first, each with its picture; a tap opens a copy (FLD-f step 1). */
    private fun screenDrawings(anchor: View) {
        fileIo.execute {
            val found = cc.joycreator.joybrush.android.library.ScreenDrawings.list(this)
            ui.post {
                if (destroyed) return@post
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                if (found.isEmpty()) box.addView(drawerText("Nothing here yet. What you draw over other apps with the floating recorder shows up here.", 14f).apply {
                    setPadding(dp(10), dp(8), dp(10), dp(8)) })
                val rows = ArrayList<Pair<TextView, File>>()
                for (one in found) {
                    val name = cc.joycreator.joybrush.android.library.ScreenDrawings.plainName(one.name)
                    val whenWords = cc.joycreator.joybrush.android.library.EarlierVersions.words(one.modified)
                    val row = menuRow("$name\n$whenWords", "Open a copy of $name. The screen drawing stays as it is") {
                        openScreenDrawing(name) { one.file.inputStream() }
                    } as TextView
                    screenDrawingPicture(row, null)
                    rows.add(row to one.file)
                    box.addView(row)
                }
                box.addView(menuRow("From a file…", "Pick a screen drawing's project file, one from another phone say") { askWhichToOpen() })
                popovers.show(scrollingBelow(box, anchor), anchor, Popovers.Side.BELOW, widthDp = 280f)
                // The pictures come one at a time: each drawing is read whole for its own. A closed list asks for no more.
                referenceIo.execute {
                    val (w, h) = cc.joycreator.joybrush.android.library.ScreenDrawingImport.screen(this)
                    for ((row, file) in rows) {
                        if (destroyed || !row.isAttachedToWindow) break
                        val picture = try {
                            cc.joycreator.joybrush.android.library.ScreenDrawingImport.preview(
                                file.inputStream().use { cc.joycreator.joybrush.android.library.ScreenDrawings.read(it) }, w, h, dp(56))
                        } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
                        if (picture != null) ui.post { screenDrawingPicture(row, picture) }
                    }
                }
            }
        }
    }

    /** [picture] at the start of its row, in a square of one size whatever its shape, so no row moves as they arrive. */
    private fun screenDrawingPicture(row: TextView, picture: Bitmap?) {
        val side = dp(56)
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        if (picture != null) android.graphics.Canvas(square).drawBitmap(picture, (side - picture.width) / 2f, (side - picture.height) / 2f, null)
        val d = android.graphics.drawable.BitmapDrawable(resources, square)
        d.setBounds(0, 0, side, side)
        row.setCompoundDrawablesRelative(d, null, null, null)
        row.compoundDrawablePadding = dp(10)
        row.setPadding(dp(10), dp(5), dp(10), dp(5))
    }

    private var openingScreenDrawing = false

    /** A copy of a screen drawing as a new drawing on a screen of its own; the drawing here is saved as it closes, as with Open…. */
    private fun openScreenDrawing(name: String?, open: () -> java.io.InputStream) {
        if (openingScreenDrawing) return
        openingScreenDrawing = true
        ui.postDelayed({ if (openingScreenDrawing && !destroyed) toast("Copying the screen drawing…") }, 700)
        fileIo.execute {
            var why = cc.joycreator.joybrush.android.library.ScreenDrawingImport.NOT_MADE
            val made = try { cc.joycreator.joybrush.android.library.ScreenDrawingImport.bringIn(this, name, open) }
                catch (e: cc.joycreator.joybrush.android.library.ScreenDrawingImport.Refused) { why = e.message ?: why; null }
                catch (e: Exception) { android.util.Log.w("JoyBrushScreen", "screen drawing not copied", e); null }
            ui.post {
                openingScreenDrawing = false
                if (destroyed) return@post
                if (made == null) { toast(why); return@post }
                made.note?.let { made.intent.putExtra(EXTRA_OPEN_NOTE, it) }
                startActivity(made.intent)
                finish()
            }
        }
    }

    /** File thread: copies [uri] in as a new Library drawing and returns its file name. */
    private fun importAsNewDrawing(uri: Uri): String {
        // A drawing is a zip with its document inside; anything else is refused before a Library entry is made.
        val isDrawing = contentResolver.openInputStream(uri)?.use { input ->
            java.util.zip.ZipInputStream(input.buffered()).use { zip ->
                generateSequence { zip.nextEntry }.take(64).any { it.name == "document.json" }
            }
        } ?: false
        if (!isDrawing) throw JbArchiveException("not a JoyBrush drawing")
        val library = cc.joycreator.joybrush.android.library.DrawingLibrary
        val fresh = library.create(this) ?: throw JbArchiveException("a new drawing could not be made")
        val target = library.fileToOpen(this, library.openIntent(this, fresh))
            ?: throw JbArchiveException("this device has no drawing folder")
        val part = File(target.parentFile, target.name + ".part")
        try {
            (contentResolver.openInputStream(uri) ?: throw JbArchiveException("the file could not be read")).use { input ->
                part.outputStream().use { input.copyTo(it); it.fd.sync() }
            }
            // A half-copied file has its document near the front and no end: refused here, not listed as a broken drawing.
            if (!cc.joycreator.joybrush.androidkit.io.DrawingVersions.isWhole(part))
                throw JbArchiveException("that file is not all there; copy it again")
            if (!part.renameTo(target)) throw JbArchiveException("the drawing could not be put in place")
        } catch (e: Exception) {
            part.delete()
            try { library.delete(this, fresh) } catch (_: Exception) { }
            throw e
        }
        // Named after the file it came from ("Dino walk.joybrush" -> "Dino walk"), else it keeps "Drawing n".
        displayNameOf(uri)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }?.let { library.rename(this, fresh, it) }
        return fresh
    }

    private fun displayNameOf(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) { null }

    /**
     * Puts a drawing on the canvas, or says why it cannot go there and leaves the drawing that is
     * already there alone. UI thread.
     */
    private fun requestOpen(selection: StagedDrawing) {
        // A screen whose drawing did not open has none to replace: what it opened would be saved over the file that is safe.
        if (destroyed || drawingUnopened) { selection.close(); return }
        saves.request(SaveReason.EXPLICIT, SaveDest.Open(selection))
    }

    private fun showContents(contents: JbContents, keepRecoveryCopy: Boolean = true, onLoaded: (Boolean) -> Unit = {}) {
        if (destroyed) { onLoaded(false); return }
        try {
            canvas.checkContents(contents)
            val version = ++drawingLoadVersion
            ++recoveryVersion // A selected drawing supersedes any recovery already reading disk.
            recoveryTimeout?.let { ui.removeCallbacks(it) }
            recoveryTimeout = null
            fileIo.execute {
                val problem = try {
                    if (keepRecoveryCopy) recovery.rememberOpened(contents)
                    null
                } catch (e: Exception) { e.message ?: "the recovery copy could not be kept" }
                ui.post {
                    if (destroyed || version != drawingLoadVersion) { onLoaded(false); return@post }
                    if (problem != null) {
                        if (recoveringDrawing) finishGraphicsRecovery()
                        toast("That drawing could not be opened safely: $problem")
                        onLoaded(false)
                        return@post
                    }
                    uploadContents(contents) { loaded ->
                        if (loaded) finishGraphicsRecovery()
                        onLoaded(loaded)
                    }
                }
            }
        } catch (e: JbArchiveException) {
            toast(e.message ?: "that drawing cannot be opened")
            onLoaded(false)
        }
    }

    private fun uploadContents(contents: JbContents, onLoaded: (Boolean) -> Unit) {
        endSelection()   // the drawing the lines belonged to is about to be replaced
        canvas.load(contents, { why ->
            // The file could not be read while it was being shown: the canvas is empty and must not be saved over it.
            workingSaveAllowed = false
            ui.removeCallbacks(idleSave)
            if (!destroyed) toast(why)
            onLoaded(false)
        }) {
            // Loading reports a history change; it is not a new edit, and the old drawing's guide steps are gone with it.
            guideHistory.clear(); canvasHistoryMoves = 0
            changes = 0
            ui.removeCallbacks(idleSave)
            workingSaveAllowed = true
            workingPath()?.let { WorkingFileOwners.claim(it, this) }
            strokeSaveClock.reset(android.os.SystemClock.elapsedRealtime())
            onLoaded(!destroyed)
        }
    }

    private fun recoverGraphics(documentId: String) {
        if (destroyed || !canvas.needsRecovery) return
        endSelection()
        recoveringDrawing = true
        workingSaveAllowed = false
        overlaysView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        ui.removeCallbacks(idleSave)
        canvas.cancelInterruptedStroke()
        val attempt = ++recoveryVersion
        val loadVersion = drawingLoadVersion
        android.util.Log.i("JoyBrushSave", "the graphics were lost: restoring the drawing from its last save (attempt $attempt)")
        recoveryTimeout?.let { ui.removeCallbacks(it) }
        recoveryTimeout = Runnable {
            if (!destroyed && attempt == recoveryVersion && recoveringDrawing) {
                ++recoveryVersion // A late read/upload cannot claim this timed-out attempt succeeded.
                finishGraphicsRecovery()
                toast("Your saved files are safe. Restoration timed out; close and reopen JoyBrush.")
            }
        }.also { ui.postDelayed(it, 30_000L) }
        toast("Restoring your drawing…")
        // The single file executor places this AFTER every write already in progress.
        fileIo.execute {
            val contents = try { recovery.read(documentId) }
                catch (_: OutOfMemoryError) { null }
                catch (_: Exception) { null }
            ui.post {
                if (destroyed || attempt != recoveryVersion || loadVersion != drawingLoadVersion) return@post
                if (!canvas.needsRecovery) { finishGraphicsRecovery(); return@post }
                if (contents == null) {
                    finishGraphicsRecovery()
                    toast("Your saved files are safe, but the drawing could not be restored. Close and reopen JoyBrush.")
                    return@post
                }
                val unsaved = changes > 0
                try {
                    canvas.checkContents(contents)
                    uploadContents(contents) { loaded ->
                        if (attempt != recoveryVersion) return@uploadContents
                        finishGraphicsRecovery()
                        android.util.Log.i("JoyBrushSave", "after lost graphics the drawing ${if (loaded) "is back" else "COULD NOT BE SHOWN"}; unsaved marks at the time: $unsaved")
                        if (loaded) toast(if (unsaved)
                            "Recovered your last saved drawing. Recent unsaved marks may be missing; undo history restarted."
                            else "Drawing restored; undo history restarted.")
                    }
                } catch (e: JbArchiveException) {
                    finishGraphicsRecovery()
                    toast("The saved drawing was kept, but could not be restored: ${e.message}")
                }
            }
        }
    }

    private fun finishGraphicsRecovery() {
        recoveryTimeout?.let { ui.removeCallbacks(it) }
        recoveryTimeout = null
        recoveringDrawing = false
        overlaysView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        // DOC-1h: the page textures went with the graphics; send them again to the new context.
        docBoardsRef?.graphicsRestored()
        saves.drain()
        pauseViewIfDrained()
    }

    /**
     * FILE-a: "Use this view as the Library picture" pins what the screen shows now as the drawing's Library picture;
     * with one pinned the row offers to go back to the last view. The picture itself is redrawn when the person leaves
     * the drawing (that save always makes it), so nothing is saved here.
     */
    private fun coverRow(box: LinearLayout, file: String, leave: (() -> Unit) -> Unit) {
        val lib = cc.joycreator.joybrush.android.library.DrawingLibrary
        val pinned = lib.hasCover(this, file)
        box.addView(menuRow(if (pinned) "Library picture: back to the last view" else "Use this view as the Library picture",
            if (pinned) "The Library shows the part of the drawing you last looked at again"
            else "The Library shows this view of the drawing from now on, wherever you look later") { leave {
            val view = if (pinned) null else cc.joycreator.joybrush.android.library.ThumbFrame.shownRect(canvas.view, canvas.width, canvas.height)
            Thread {
                val ok = lib.setCover(this, file, view)
                runOnUiThread {
                    if (!ok) { toast("The Library picture could not be changed."); return@runOnUiThread }
                    toast(if (pinned) "The Library picture will follow your last view again." else "The Library will show this view once you leave the drawing.")
                }
            }.start()
        } })
    }

    private fun earlierVersions(anchor: View) {
        val drawing = workingFile() ?: return
        fileIo.execute {
            val versions = try { cc.joycreator.joybrush.android.library.EarlierVersions.of(drawing) } catch (_: Exception) { emptyList() }
            ui.post {
                if (destroyed) return@post
                if (versions.isEmpty()) { toast("Earlier versions of this drawing will appear here as you work"); return@post }
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                for (version in versions) {
                    val whenWords = cc.joycreator.joybrush.android.library.EarlierVersions.words(version.time)
                    val row = menuRow(whenWords, "Go back to the drawing as it was $whenWords") {
                        popovers.close()
                        fileIo.execute {
                            try {
                                val selection = version.file.inputStream().use { StagedDrawing.stage(cacheDir, it) }
                                ui.post { requestOpen(selection) }
                            } catch (e: Exception) { ui.post { if (!destroyed) toast("That version could not be opened. The drawing is as it was.") } }
                        }
                    } as android.widget.TextView
                    cc.joycreator.joybrush.android.library.EarlierVersions.picture(row, version, dp(56))
                    box.addView(row)
                }
                popovers.show(box, anchor, Popovers.Side.BELOW, widthDp = 260f)
            }
        }
    }

    private fun exportMenu(anchor: View) {
        val doc = canvas.boardDocument
        if (doc == null) { canvas.ensureBoardDocument { exportMenu(anchor) }; return }
        val whole = prefs.getBoolean(PREF_EXPORT_WHOLE, false)
        val layered = prefs.getBoolean(PREF_EXPORT_LAYERED, false)
        val paper = prefs.getBoolean(PREF_EXPORT_WITH_PAPER, true)
        fun pick(key: String, on: Boolean) { prefs.edit().putBoolean(key, on).apply(); exportMenu(anchor) }
        fun mark(on: Boolean) = if (on) "●  " else "○  "
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(menuRow(mark(!whole) + "This board", "Export the selected board, or the page when none is selected") {
            pick(PREF_EXPORT_WHOLE, false) })
        box.addView(menuRow(mark(whole) + "Whole drawing", "Export everything you have drawn, cropped to it") {
            pick(PREF_EXPORT_WHOLE, true) })
        box.addView(menuRow(mark(!layered) + "Flat picture", "One picture with every layer merged (PNG)") {
            pick(PREF_EXPORT_LAYERED, false) })
        box.addView(menuRow(mark(layered) + "Layered file", "Every layer kept separate (OpenRaster: opens in Krita, GIMP and MyPaint)") {
            pick(PREF_EXPORT_LAYERED, true) })
        // A board's flat picture has its own sheet (PNG, GIF, sprite sheet…) with its own paper switch.
        val ownSheet = !whole && !layered
        if (!ownSheet) box.addView(menuRow(if (paper) "☑  Include the paper" else "☐  Include the paper",
            "Put the paper under the drawing, or leave it transparent") {
                prefs.edit().putString(PREF_STUDIO_PAPER_PICK + doc.id, if (paper) "off" else "on").apply()
                pick(PREF_EXPORT_WITH_PAPER, !paper) })
        // EVD-f: straight into the Joy Creator folder (it shows in the Library), or Android's save screen each time.
        if (com.fadcam.joyfolder.android.JoyFolderHome.isChosen(this)) {
            val toFolder = prefs.getBoolean(PREF_EXPORT_TO_FOLDER, true)
            box.addView(menuRow(if (toFolder) "☑  Save into the Joy Creator folder" else "☐  Save into the Joy Creator folder",
                if (toFolder) "Exports go straight into your Joy Creator folder and show in the Library. Untick to choose where each time"
                else "You choose where each export goes. Tick to save straight into your Joy Creator folder") { pick(PREF_EXPORT_TO_FOLDER, !toFolder) })
        }
        box.addView(menuRow(if (ownSheet) "Choose a format  ›" else "Export  ›", "Choose where to save it") {
            if (ownSheet) { pngOptions(anchor); return@menuRow }
            val boardId = if (whole) null else boardController?.selectedBoardId
                ?: doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id
            if (!whole && boardId == null) { toast("Choose a board to export"); return@menuRow }
            boardController?.stopPreview()
            pendingPng = PngTarget(doc.id, boardId, null, paper, layered)
            // The drawing's name as the library shows it ("Drawing 3"), not the document's internal one.
            val name = if (boardId != null) doc.boards.first { it.id == boardId }.name
                else workingFile()?.let { f -> cc.joycreator.joybrush.android.library.DrawingLibrary.list(this).firstOrNull { it.file == f.name }?.name } ?: doc.name
            launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (layered) typeFor("ora") else "image/png"
                putExtra(Intent.EXTRA_TITLE, cc.joycreator.joybrush.core.export.AnimExport.safeBaseName(name) + if (layered) ".ora" else ".png")
            }, REQUEST_EXPORT_PNG)
        })
        // JBX-19: the editable lines as a vector file, for the board or the whole drawing chosen above. One tap, one picker.
        box.addView(menuRow("Export as SVG  ›", "Sharp at any size: editable lines stay lines; words and paint go in as pictures") {
            val boardId = if (whole) null else boardController?.selectedBoardId
                ?: doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id
            if (!whole && boardId == null) { toast("Choose a board to export"); return@menuRow }
            boardController?.stopPreview()
            pendingPng = PngTarget(doc.id, boardId, null, paper, layered = false, svg = true)
            val name = if (boardId != null) doc.boards.first { it.id == boardId }.name
                else workingFile()?.let { f -> cc.joycreator.joybrush.android.library.DrawingLibrary.list(this).firstOrNull { it.file == f.name }?.name } ?: doc.name
            launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/svg+xml"
                putExtra(Intent.EXTRA_TITLE, cc.joycreator.joybrush.core.export.AnimExport.safeBaseName(name) + ".svg")
            }, REQUEST_EXPORT_PNG)
        })
        // JBX-19: the layers as a Photoshop file (.psd), for Photoshop, Affinity, Krita, GIMP and Clip Studio. One tap, one picker.
        box.addView(menuRow("Export as Photoshop (PSD)  ›", "Every layer kept separate, with its blend mode and opacity") {
            val boardId = if (whole) null else boardController?.selectedBoardId
                ?: doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id
            if (!whole && boardId == null) { toast("Choose a board to export"); return@menuRow }
            boardController?.stopPreview()
            pendingPng = PngTarget(doc.id, boardId, null, paper, layered = true, psd = true)
            val name = if (boardId != null) doc.boards.first { it.id == boardId }.name
                else workingFile()?.let { f -> cc.joycreator.joybrush.android.library.DrawingLibrary.list(this).firstOrNull { it.file == f.name }?.name } ?: doc.name
            launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = typeFor("psd")
                putExtra(Intent.EXTRA_TITLE, cc.joycreator.joybrush.core.export.AnimExport.safeBaseName(name) + ".psd")
            }, REQUEST_EXPORT_PNG)
        })
        // JBX-20: the flat picture as a JPEG or WebP (small files for sharing). Clear parts become white: neither keeps transparency.
        for (fmt in listOf(cc.joycreator.joybrush.androidkit.io.PictureFormat.JPEG, cc.joycreator.joybrush.androidkit.io.PictureFormat.WEBP)) {
            box.addView(menuRow("Export as ${fmt.label}  ›", "One merged picture as a ${fmt.label} file (clear parts become white)") {
                val boardId = if (whole) null else boardController?.selectedBoardId
                    ?: doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id
                if (!whole && boardId == null) { toast("Choose a board to export"); return@menuRow }
                boardController?.stopPreview()
                pendingPng = PngTarget(doc.id, boardId, null, paper, layered = false, format = fmt)
                val name = if (boardId != null) doc.boards.first { it.id == boardId }.name
                    else workingFile()?.let { f -> cc.joycreator.joybrush.android.library.DrawingLibrary.list(this).firstOrNull { it.file == f.name }?.name } ?: doc.name
                launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = fmt.mime
                    putExtra(Intent.EXTRA_TITLE, cc.joycreator.joybrush.core.export.AnimExport.safeBaseName(name) + fmt.extension)
                }, REQUEST_EXPORT_PNG)
            })
        }
        // Owner, 16 Nov: "I see export to file. I don't see export to another place." The whole drawing goes to Studio
        // too, as one picture: a new project made of it, or a layer in a project you pick there (FX-1 carries it over).
        // DOOR-4: a drawing that started as a Studio frame goes back into that project, as a new layer, with no question.
        // It goes back as exactly the frame's page (the drawing's own board), so it lands over the picture it was painted
        // on; paint past the frame's edge stays here. Offered whichever of the choices above is ticked.
        val back = studioReturn != null
        val page = if (back) doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id else null
        if (back || (whole && !layered)) box.addView(menuRow(if (back) "Back to Studio  ›" else "Send to Studio  ›",
            if (back && studioItem != null) "Put this drawing back in place of the Studio picture you painted on"
            else if (back) "Put what you painted into your Studio project as a new layer, without the frame" else "Open the whole drawing in Studio as a picture",
            icon = com.fadcam.studiokit.R.drawable.ic_send_to_studio) {   // owner 12-10: Studio's icon with an arrow into it, wherever Send to Studio is
            popovers.close()
            startSendToStudio(doc, page, paper)?.let { toast(it) }
        })
        // AVA-k: a drawing opened from another room (an Avatar part) goes back to it, as its page with no paper.
        partReturn?.let { ask ->
            box.addView(menuRow("Back to ${ask.label}  ›", "Put this drawing back in ${ask.label}, in place of the picture you painted on") {
                popovers.close()
                startSendToPart(doc)?.let { toast(it) }
            })
        }
        popovers.show(box, anchor, Popovers.Side.BESIDE, widthDp = 240f)
    }

    /** Send to / Back to Studio (the Export menu's row, and Joybot's hands): null = started, else why not, in words. */
    private fun startSendToStudio(doc: cc.joycreator.joybrush.core.doc.JbDocument, page: String?, paper: Boolean): String? {
        boardController?.stopPreview()
        val name = workingFile()?.let { f -> cc.joycreator.joybrush.android.library.DrawingLibrary.list(this).firstOrNull { it.file == f.name }?.name } ?: doc.name
        // The receiver owns exactly this kind of folder in the cache, and deletes it once it has the picture.
        val stage = File(cacheDir, "jb-board-export-" + java.util.UUID.randomUUID())
        if (!stage.mkdirs()) return "Couldn't prepare the picture"
        toast("Preparing picture…")
        // What is painted from here on is owed anew.
        if (studioReturn != null) { goingToStudio = true; owedToStudio = false }
        // Back to the project it came from: as before. Anywhere else Studio gets both and decides by where it lands.
        val twin = studioReturn == null && !doc.paper.screenTransparent
        requestExport(SaveDest.Png(
            Uri.fromFile(File(stage, cc.joycreator.joybrush.core.export.AnimExport.safeBaseName(name) + ".png")),
            PngTarget(doc.id, page, null, !twin && cc.joycreator.joybrush.android.handoff.StudioPaper.under(paper, studioItem),
                layered = false, toStudio = true, paperTwin = twin,
                frame = cc.joycreator.joybrush.android.handoff.StudioReturn.frameOf(intent))))
        return null
    }

    /** JBF-1: the page (the chosen board, else the drawing's page, else all of it) as a PNG on its paper, then Android's share sheet. */
    private fun startSharePicture() {
        popovers.close()
        val doc = canvas.boardDocument
        if (doc == null) { canvas.ensureBoardDocument { startSharePicture() }; return }
        boardController?.stopPreview()
        val board = boardController?.selectedBoardId ?: doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id
        val name = workingFile()?.let { f -> cc.joycreator.joybrush.android.library.DrawingLibrary.list(this).firstOrNull { it.file == f.name }?.name } ?: doc.name
        val file = cc.joycreator.joybrush.android.board.FolderExport.stage(cacheDir, cc.joycreator.joybrush.core.export.AnimExport.safeBaseName(name) + ".png")
        toast("Preparing picture…")
        requestExport(SaveDest.Png(Uri.fromFile(file),
            PngTarget(doc.id, board, null, prefs.getBoolean(PREF_EXPORT_WITH_PAPER, true), toShare = true)))
    }

    private fun sharePicture(picture: Uri) {
        val file = picture.path?.let { File(it) } ?: return
        try { startActivity(cc.joycreator.joybrush.android.handoff.SharePicture.chooser(this, file)) }
        catch (e: ActivityNotFoundException) { toast("This phone has no app to share a picture with.") }
    }

    /** AVA-k: the room this drawing goes back to (PartReturn), or null. */
    private val partReturn: cc.joycreator.joybrush.android.handoff.PartReturn.Ask?
        get() = cc.joycreator.joybrush.android.handoff.PartReturn.read(intent)

    /** Back to the asking room: the drawing's page (else the whole drawing) as a transparent PNG. Null = started. */
    private fun startSendToPart(doc: cc.joycreator.joybrush.core.doc.JbDocument): String? {
        if (partReturn == null) return "Nowhere to send it back to"
        boardController?.stopPreview()
        val page = doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.id
        val stage = File(cacheDir, "jb-part-return-" + java.util.UUID.randomUUID())
        if (!stage.mkdirs()) return "Couldn't prepare the picture"
        toast("Preparing picture…")
        requestExport(SaveDest.Png(Uri.fromFile(File(stage, "part.png")),
            PngTarget(doc.id, page, null, includePaper = false, layered = false, toPart = true)))
        return null
    }

    private fun sendPictureToPart(picture: Uri) {
        val png = picture.path?.let { File(it) } ?: return
        val ask = partReturn ?: run { png.parentFile?.deleteRecursively(); return }
        try {
            startActivity(cc.joycreator.joybrush.android.handoff.PartReturn.handBack(this, ask, png))
        } catch (e: android.content.ActivityNotFoundException) {
            png.parentFile?.deleteRecursively()
            toast("${ask.label} isn't there to take it back")
        }
    }

    private fun studioPaperPick(): String? =
        canvas.boardDocument?.let { prefs.getString(PREF_STUDIO_PAPER_PICK + it.id, null) }

    /** FX-1: the picture just written for Studio is handed over, as a board is (with a picture of this screen for the show). */
    private fun sendPictureToStudio(picture: Uri) {
        goingToStudio = false
        backWatch.sync()
        val stage = picture.path?.let { File(it).parentFile } ?: return
        val go = Intent().setClassName(packageName, "com.fadcam.ui.faditor.sprite.JoyBrushBoardImportActivity")
            .putExtra("joybrush_board_bundle", stage.absolutePath)
            .putExtra("joybrush_board_studio", true)
            .putExtra("joybrush_board_image", true)
            .putExtra(cc.joycreator.joybrush.android.handoff.StudioPaper.EXTRA_PICK, studioPaperPick())
            .putExtra(cc.joycreator.joybrush.android.handoff.StudioReturn.EXTRA_PROJECT, studioReturn)
            .putExtra(cc.joycreator.joybrush.android.handoff.StudioReturn.EXTRA_ITEM, studioItem)
        if (cc.joycreator.joybrush.android.handoff.RoomShot.wanted(this))
            cc.joycreator.joybrush.android.handoff.RoomShot.capture(this, canvas, joybotBtn) {
                if (destroyed) stage.deleteRecursively() else { startActivity(go); overridePendingTransition(0, 0) }
            }
        else startActivity(go)
    }

    /** The chosen export, encoded in full before the destination is touched. File thread. */
    /**
     * TWEEN-LIVE: a board export's in-betweens, drawn by the live engine (same replay as playback). Null when the board
     * has no tweening frame, so plain exports never wait on the paint thread.
     */
    private fun tweenTilesFor(contents: cc.joycreator.joybrush.androidkit.io.JbContents, boardId: String):
            ((cc.joycreator.joybrush.core.anim.TweenFrameSample) -> Map<Triple<String, String, String>, ByteArray?>)? {
        val board = contents.doc.boards.firstOrNull { it.id == boardId } ?: return null
        if (!cc.joycreator.joybrush.core.anim.TweenPlayback.hasTween(board)) return null
        val frames = board.frames
        return { sample -> canvas.tweenExportTiles(boardId, frames, sample) }
    }

    /** TWEEN-LIVE: Play all's in-betweens, any clip, by the same engine replay. Null when no clip tweens. */
    private fun sceneTweenTilesFor(contents: cc.joycreator.joybrush.androidkit.io.JbContents): cc.joycreator.joybrush.androidkit.io.SceneTweenTiles? {
        val clips = contents.doc.boards.filter { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION &&cc.joycreator.joybrush.core.anim.TweenPlayback.hasTween(it) }
            .associate { it.id to it.frames }
        if (clips.isEmpty()) return null
        return { boardId, sample -> canvas.tweenExportTiles(boardId, clips.getValue(boardId), sample) }
    }

    private fun exportBytes(contents: JbContents, t: PngTarget, onNothing: () -> Unit = {}, onWarning: (String) -> Unit = {}): ByteArray {
        val board = t.boardId
        if (t.svg) {
            val svg = cc.joycreator.joybrush.androidkit.io.SvgDrawingExport.encodeDrawing(contents, board, t.frameId, t.includePaper)
            if (svg.warnings.isNotEmpty()) onWarning(svg.warnings.joinToString(". "))
            return svg.svg.toByteArray(Charsets.UTF_8)
        }
        val shown = cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(contents)
        if (t.frame != null) {
            val alone = cc.joycreator.joybrush.androidkit.io.PaintAlone.of(shown, t.frame)
            if (alone == null) onWarning("The Studio frame itself was changed, so the whole picture went back")
            else if (cc.joycreator.joybrush.androidkit.io.PaintAlone.isEmpty(alone)) { onNothing(); throw JbArchiveException("nothing was painted") }
            else return cc.joycreator.joybrush.androidkit.io.AndroidStillEncoder.encodeRegion(
                CanvasPng.boardContents(alone, t.boardId ?: alone.doc.boards.first().id, t.frameId), null, false, t.format, onWarning)
        }
        if (!t.layered) {
            // EVD-p: rendered in bands straight into the file, so any page up to ExportPicture.MAX_PICTURE_PX exports whole.
            return if (board == null) cc.joycreator.joybrush.androidkit.io.AndroidStillEncoder.encodeRegion(shown,
                cc.joycreator.joybrush.androidkit.io.ExportPicture.wholeDrawing(shown), t.includePaper, t.format, onWarning)
            else cc.joycreator.joybrush.androidkit.io.AndroidStillEncoder.encodeRegion(
                CanvasPng.boardContents(shown, board, t.frameId), null, t.includePaper, t.format, onWarning)
        }
        error("a layered file is written by writeLayered")
    }

    /** The layers as a Photoshop or OpenRaster file, straight into [out]; [spoolDir] holds what is packed on the way. */
    private fun writeLayered(out: java.io.OutputStream, contents: JbContents, t: PngTarget, spoolDir: File?, onWarning: (String) -> Unit) {
        val board = t.boardId
        val shown = cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(contents)
        if (t.psd) {
            cc.joycreator.joybrush.androidkit.io.PsdExport.write(out, shown, board ?: "", if (board == null) null else t.frameId, t.includePaper,
                onWarning = onWarning, region = if (board == null) cc.joycreator.joybrush.androidkit.io.ExportPicture.wholeDrawing(shown) else null,
                spoolDir = spoolDir)
        } else if (board == null) cc.joycreator.joybrush.androidkit.io.OraExport.write(out, shown, "", null, t.includePaper,
            onWarning = onWarning, brushLookup = null, region = cc.joycreator.joybrush.androidkit.io.ExportPicture.wholeDrawing(shown))
        else cc.joycreator.joybrush.androidkit.io.OraExport.write(out, shown, board, t.frameId, t.includePaper, null, onWarning)
    }

    private fun pngOptions(anchor: View, boardId: String? = boardController?.selectedBoardId) {
        val doc = canvas.boardDocument
        if (doc == null) { canvas.ensureBoardDocument { pngOptions(anchor, boardId) }; return }
        val board = if (boardId == null) doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }
            else doc.boards.firstOrNull { it.id == boardId }
        if (board == null) { toast("That board no longer exists"); return }
        popovers.close()
        boardController?.stopPreview()
        boardExports.show(doc,board.id)
    }

    /**
     * What THIS phone calls a file ending in [ext]. Any other type, and Android names a second copy "Board 1.psd (1)",
     * which nothing opens. Android 10 has a type of its own for .psd; where it has none, the plain one keeps the ending.
     */
    private fun typeFor(ext: String): String =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"

    private fun askWhereToSave() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = JB_MIMETYPE
            putExtra(Intent.EXTRA_TITLE, copyName())
        }
        launch(intent, REQUEST_SAVE_COPY)
    }

    /**
     * "Open…" shows every file, not just the ones a provider happens to have typed as a Joy Brush
     * drawing: a `.joybrush` that arrived through a file manager or a download is usually typed
     * `application/zip` or `application/octet-stream`, and a picker that hides it is a drawing the
     * person cannot get back. Picking the wrong file is harmless — the archive refuses it in words.
     */
    private fun askWhichToOpen() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, OPENABLE_TYPES)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launch(intent, REQUEST_OPEN)
    }

    /** A device with no document picker at all must say so, not take the screen down with it. */
    private fun launch(intent: Intent, request: Int) {
        // EVD-f: an export goes straight into the Joy Creator folder: no save screen, no "which app" chooser. It is
        // written to a staged file as the save screen's file would be, and filed into the folder when it is done.
        if ((request == REQUEST_EXPORT_PNG || request == REQUEST_BOARD_EXPORT) && intent.action == Intent.ACTION_CREATE_DOCUMENT &&
            cc.joycreator.joybrush.android.board.FolderExport.on(this, prefs.getBoolean(PREF_EXPORT_TO_FOLDER, true))) {
            // A folder taken away (card out, renamed, permission gone) would take the finished export with it: ask where.
            if (!com.fadcam.joyfolder.android.JoyFolderHome.isReachable(this)) {
                toast("Your Joy Creator folder can't be reached just now, so choose where to save this one. Your drawing is safe.")
            } else {
            val staged = cc.joycreator.joybrush.android.board.FolderExport.stage(cacheDir, intent.getStringExtra(Intent.EXTRA_TITLE) ?: "JoyBrush export")
            onActivityResult(request, Activity.RESULT_OK, Intent().setData(Uri.fromFile(staged)))
            return
            }
        }
        try {
            startActivityForResult(intent, request)
        } catch (e: ActivityNotFoundException) {
            if (request == REQUEST_EXPORT_PNG) pendingPng = null
            if (request == REQUEST_BOARD_EXPORT) pendingBoardExport = null
            toast("This device has nowhere to save or open files")
        }
    }

    /**
     * The file picker's answer. This screen is a plain `Activity`, not a `ComponentActivity`, so it
     * has no `registerForActivityResult`; the file picker is the only thing that reaches here, and
     * a request code of its own keeps it from touching anything else that reports back.
     */
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SAVE_STAGED) { saveStaged(data?.data?.takeIf { resultCode == Activity.RESULT_OK }); return }
        if (chatMade) roomChat?.onActivityResult(requestCode, resultCode, data)
        if (unibrush?.onActivityResult(requestCode, resultCode, data) == true) return
        if (brushImports.onActivityResult(requestCode, resultCode, data)) return
        val pngTarget = if (requestCode == REQUEST_EXPORT_PNG) pendingPng.also { pendingPng = null } else null
        val boardTarget = if(requestCode == REQUEST_BOARD_EXPORT) pendingBoardExport.also { pendingBoardExport = null } else null
        if (resultCode != Activity.RESULT_OK) return
        if (requestCode == REQUEST_IMPORT_PICTURES) { importPictures(pickedUris(data)); return }
        if (requestCode == REQUEST_CAMERA_SHOT) {
            val shot = cameraShot.also { cameraShot = null }
            if (shot != null && shot.length() > 0) importPictures(listOf(Uri.fromFile(shot))) else toast("The camera gave no photo.")
            return
        }
        val uri = data?.data ?: return
        if (requestCode == REQUEST_OPEN) openFrom(uri)
        if (requestCode == REQUEST_SAVE_COPY) saveCopyTo(uri)
        if (requestCode == REQUEST_REFERENCE) pinReference(uri)
        if (requestCode == REQUEST_EXPORT_PNG) {
            if (pngTarget == null) interruptedExport(uri)
            else requestExport(SaveDest.Png(uri, pngTarget))
        }
        if(requestCode == REQUEST_BOARD_EXPORT) {
            if(boardTarget == null) interruptedExport(uri)
            else { toast("Preparing board export…"); requestExport(SaveDest.BoardExport(uri,boardTarget)) }
        }
    }

    // ── pictures in (EVD-a, EVD-b, EVD-e) ──

    private fun askForPictures() {
        popovers.close()
        val ways = cc.joycreator.joybrush.android.picture.PictureSources.photos(cc.joycreator.joybrush.android.picture.PictureImport.MOST)
        for (way in ways.dropLast(1)) try { startActivityForResult(way, REQUEST_IMPORT_PICTURES); return }
            catch (e: ActivityNotFoundException) { } catch (e: SecurityException) { }
        launch(ways.last(), REQUEST_IMPORT_PICTURES)
    }

    /** DAY-2: the layer column's + held: the ways a picture comes in, one touch each. */
    private fun pictureMenu(anchor: View) {
        if (refuseWhileLocked()) return
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(menuRow("From your photos…", "Your newest photos first; pick several at once, each gets a layer of its own") { askForPictures() })
        box.addView(menuRow("Take a photo…", "Opens the camera; the photo comes onto a new layer") { popovers.close(); takePhoto() })
        box.addView(menuRow("Paste a picture", "A picture you copied in another app, onto a new layer") { pastePictureFromClipboard() })
        box.addView(menuRow("From files…", "Pictures in your folders, on a card or in a cloud drive") {
            popovers.close(); launch(cc.joycreator.joybrush.android.picture.PictureSources.files(), REQUEST_IMPORT_PICTURES)
        })
        popovers.show(box, anchor, Popovers.Side.BESIDE, widthDp = 220f)
    }

    /** The file the camera is writing; kept through Android closing this screen behind the camera. */
    private var cameraShot: File? = null

    private fun takePhoto() {
        // The app names the camera among its permissions (recording), and then Android wants it allowed even to ask the camera app.
        val camera = android.Manifest.permission.CAMERA
        if (checkSelfPermission(camera) != android.content.pm.PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(camera), REQ_CAMERA); return }
        val into = cc.joycreator.joybrush.android.picture.PictureSources.freshShot(cacheDir, System.currentTimeMillis())
        try {
            cameraShot = into
            startActivityForResult(cc.joycreator.joybrush.android.picture.PictureSources.camera(this, into), REQUEST_CAMERA_SHOT)
        } catch (e: ActivityNotFoundException) { cameraShot = null; toast("There is no camera app on this device.") }
    }

    /** The picker's pictures: several come as clip data, one as plain data. */
    private fun pickedUris(data: Intent?): List<Uri> {
        val clip = data?.clipData
        if (clip != null && clip.itemCount > 0) return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        return listOfNotNull(data?.data)
    }

    /**
     * EVD-b: a picture copied in another app onto a new layer. JoyBrush's own copied paint (Select's Copy also offers
     * a PNG to other apps) pastes its exact tiles instead.
     */
    private fun pastePictureFromClipboard() {
        popovers.close()
        val uri = cc.joycreator.joybrush.android.picture.ClipboardPictures.find(this)
        if (uri == null) { toast("There is no picture to paste. Copy a picture in another app first."); return }
        val ours = uri.authority == "$packageName.provider" && uri.path?.contains("jb-clipboard") == true
        if (ours && cc.joycreator.joybrush.android.select.SystemPaintClipboard.isLines(uri)) {
            if (cc.joycreator.joybrush.android.select.LineSelectionClipboard.hasLines) selection?.let { s -> takeSelectToPlace(); s.pasteCopiedLines(); return }
        } else if (ours && cc.joycreator.joybrush.android.select.PaintClipboard.clip != null) {
            selection?.let { s -> takeSelectToPlace(); s.pastePaint(); return }
        }
        importPictures(listOf(uri))
    }

    /**
     * EVD-a / EVD-e: [uris] onto the drawing, each on a new layer of its own, fitted into the part of the page on screen
     * (several share it side by side). Read off the main thread; laid down as ONE undo step. The last one stays selected
     * with Select in the hand, so its box moves, sizes and corners it at once.
     */
    private fun importPictures(uris: List<Uri>, waited: Int = 0, at: Pair<Float, Float>? = null) {
        if (uris.isEmpty() || destroyed) return
        // JBO-3: a brand-new drawing has no page size until the canvas has been laid out; wait for it. A screen Android
        // built again for the picker's answer is still opening its drawing: wait for that too (30 s at most).
        if ((canvas.pageWidth <= 0 || loadingDrawing) && waited < 300) { ui.postDelayed({ importPictures(uris, waited + 1, at) }, 100L); return }
        if (!joybotEnv.ready() || canvas.pageWidth <= 0) { toast("The drawing is still opening; try again in a moment."); return }
        // [at]: where on the screen they were dropped from another app
        val area = pictureArea().let { a -> if (at == null) a else canvas.view.screenToDoc(at.first, at.second).let { (x, y) ->
            cc.joycreator.joybrush.android.picture.PicturePlacement.areaAt(a, x, y) } }
        if (uris.size > 1) toast("Bringing in ${minOf(uris.size, cc.joycreator.joybrush.android.picture.PictureImport.MOST)} pictures…")
        referenceIo.execute {
            val made = cc.joycreator.joybrush.android.picture.PictureImport.prepare(contentResolver, uris, area)
            // Laid down only in front: a paused screen draws nothing, so paint put down then could not be saved.
            ui.post { if (destroyed) return@post; if (inFront) layDownPictures(made, uris.size) else whenInFront += { layDownPictures(made, uris.size) } }
        }
    }

    /** The part of the page on screen, where brought-in pictures go (document px). */
    private fun pictureArea(): cc.joycreator.joybrush.core.doc.RectPx {
        val w = canvas.width.toFloat(); val h = canvas.height.toFloat()
        return cc.joycreator.joybrush.android.picture.PicturePlacement.visibleArea(
            listOf(0f to 0f, w to 0f, w to h, 0f to h).map { (x, y) -> canvas.view.screenToDoc(x, y) }, canvas.pageRect)
    }

    /** SelectPaintBench (EVD-m/n/o): [bitmaps] brought in as a picker's photos are, without the picker (main thread). */
    private val wordsScreen = object : cc.joycreator.joybrush.android.bench.WordsBench.Screen {
        override val select get() = selection
        override val text by lazy { textTool() }
        override val outFolder get() = File(cacheDir, "words-bench")
        override fun export(contents: JbContents, svg: Boolean, paper: Boolean) = exportBytes(contents, PngTarget(contents.doc.id, null, null, paper, svg = svg))
        override fun startBoard() { boardController?.startPlacing(cc.joycreator.joybrush.core.doc.BoardKind.CANVAS) }
    }

    /** PenButtonBench (W1-P030, W1-P031): in bench mode the finger and pen settings are never written; brushes and colours are put back. */
    private val penScreen = object : cc.joycreator.joybrush.android.bench.PenButtonBench.Screen {
        private val colours get() = getSharedPreferences("faditor_color_picker", MODE_PRIVATE)
        override var slots get() = penTricksNow()
            set(v) { fingerModes.change { it.copy(penButtons = v.encode()) } }
        override fun keep(): () -> Unit {
            val savedTools = prefs.getString(PREF_TOOLS, null); val savedTuning = prefs.getString(PREF_TUNING, null); val recents = colours.getString("recents", null)
            return {
                prefs.edit().putString(PREF_TOOLS, savedTools).putString(PREF_TUNING, savedTuning).apply()
                colours.edit().putString("recents", recents).apply()
            }
        }
        override fun brushes() = tunedBrushes()
        override fun take(b: BrushPreset) { tools = tools.pick(b); applyTool() }
        override fun recentColours(newestFirst: List<Int>) = newestFirst.reversed().forEach { ColorRecents.push(this@JoyBrushActivity, it) }
        override fun selectBoard(id: String) { boardController?.select(id) }
        override val playing get() = boardController?.playing == true
        override val onion get() = boardController?.onionShown == true
    }

    private fun benchBringIn(bitmaps: List<android.graphics.Bitmap>) {
        val cells = cc.joycreator.joybrush.android.picture.PicturePlacement.cells(bitmaps.size, pictureArea())
        layDownPictures(bitmaps.mapIndexed { i, b -> cc.joycreator.joybrush.android.picture.PictureImport.fromBitmap(b, "bench ${i + 1}", cells[i]) }, bitmaps.size)
    }

    private val afterStroke = ArrayList<() -> Unit>()

    private fun layDownPictures(made: List<cc.joycreator.joybrush.android.picture.PictureImport.Prepared>, asked: Int) {
        // A layer cannot be added under the pen: it goes down when the stroke ends.
        if (canvas.strokeInProgress) { afterStroke += { layDownPictures(made, asked) }; return }
        val s = selection
        val good = made.filter { it.clip != null }
        val tag = "JoyBrushImport"
        if (s == null || good.isEmpty()) {
            val why = made.firstOrNull()?.problem ?: "the Select tool isn't ready yet"
            android.util.Log.i(tag, "nothing placed: $why")
            toast(if (made.size == 1) "That picture couldn't be brought in: $why." else "None of those pictures could be brought in: $why.")
            return
        }
        endSelection()
        takeSelectToPlace()
        canvas.beginUndoGroup()
        var placed = 0
        try {
            for ((i, p) in good.withIndex()) {
                if (i > 0) s.tool.end()   // the one before settles where it was put; the last stays selected
                if (!canvas.addLayer()) break
                canvas.renameLayer(canvas.activeLayerId, p.name)
                if (!s.placePaint(p.clip!!)) break
                placed++
                android.util.Log.i(tag, "placed \"${p.name}\" ${p.w}x${p.h} on layer ${canvas.activeLayerId}")
            }
        } finally { canvas.endUndoGroup("import-pictures-${System.nanoTime()}") }
        val missed = made.size - placed + (asked - made.size)
        android.util.Log.i(tag, "placed $placed of $asked pictures")
        if (placed == 0) handBackAfterPlacing(nothingPlaced = true)
        // Saved now, not at the next quiet autosave: ending the app in between lost them.
        if (placed > 0) {
            android.util.Log.i(tag, "save asked: busy ${saves.busy}, waiting ${saves.pending}, stroke ${canvas.strokeInProgress}")
            saves.request(SaveReason.IDLE, SaveDest.Working)
        }
        toast(when {
            placed == 0 -> "No room for another layer, so nothing was brought in."
            placed == 1 && missed == 0 -> "Picture on a new layer. Drag its box to move it; the corners size it."
            missed == 0 -> "$placed pictures, each on its own layer. The last is selected: drag its box to move it."
            else -> "$placed pictures brought in, each on its own layer; $missed couldn't be (unreadable, or no room for more layers)."
        })
    }

    /** Select in the hand (the strip's Select chosen), as the Text tool's words land. */
    private fun takeSelectInHand() {
        val sel = selection ?: return
        leaveFill()
        if (!selectInHand) {
            selectInHand = true
            sel.selectToolInHand = true
            strip.showSelect(shown = true, chosen = true)
            applyTool()
        }
    }

    // ── JB-sel2: Select only while something is being placed ──

    private val placing = cc.joycreator.joybrush.core.chrome.PlacingHand()

    /** Select in the hand to put something in place; what was in the hand comes back once it is down. */
    private fun takeSelectToPlace() {
        placing.begin(handNow())
        takeSelectInHand()
    }

    /** After the touch or tap that ended the selection is over: a second photo, or paint picked up again, is a selection still. */
    private fun handBackAfterPlacing(nothingPlaced: Boolean = false) {
        ui.post {
            if (destroyed || !selectInHand || selection?.tool?.selection != null) return@post
            val h = placing.back(nothingPlaced) ?: return@post
            when (h.kind) {
                cc.joycreator.joybrush.core.chrome.LastTool.Kind.FILL -> takeFill()
                cc.joycreator.joybrush.core.chrome.LastTool.Kind.CLONE -> { takeClone(); loadCloneSettings() }
                else -> { leaveSelect(); applyTool() }
            }
        }
    }

    // ── exports into the Joy Creator folder (EVD-f, LIB-x1) ──

    /** The staged file of an export bound for the folder, or null (a place the person chose). */
    private fun stagedExport(dest: SaveDest): File? {
        val uri = when (dest) { is SaveDest.Png -> dest.uri; is SaveDest.BoardExport -> dest.uri; else -> return null }
        if (uri.scheme != "file") return null
        return File(uri.path ?: return null).takeIf { cc.joycreator.joybrush.android.board.FolderExport.isStaged(cacheDir, it) }
    }

    /**
     * A finished export: one bound for the folder is filed there first, then the notice says so with Watch and Show in
     * Library (the app's own notice); one saved where the person chose just says it was exported.
     */
    private fun exported(dest: SaveDest, words: String, warnings: List<String>) {
        val staged = stagedExport(dest)
        if (staged == null) { toast((listOf(words) + warnings).joinToString(". ")); return }
        fileInFolder(staged, words, warnings) { chosenPlace(dest)?.let(exportNote::end) }
    }

    private fun fileInFolder(staged: File, words: String, warnings: List<String> = emptyList(), tried: () -> Unit = {}) {
        val app = applicationContext
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute {
            val (rel, why) = try { cc.joycreator.joybrush.android.board.FolderExport.file(app, staged) to null }
                catch (e: Exception) { android.util.Log.w("JoyBrushExport", "not filed into the folder", e); null to (e.message ?: "it could not be saved there") }
            tried()
            ui.post {
                if (rel == null) {
                    if (!staged.isFile) { cc.joycreator.joybrush.android.chrome.JbPopups.note(app, "Couldn't put the export in your Joy Creator folder: $why. Your drawing is safe."); return@post }
                    if (destroyed) {
                        prefs.edit().putString(PREF_STAGED, staged.path).apply()
                        cc.joycreator.joybrush.android.chrome.JbPopups.note(app, "Couldn't put the export in your Joy Creator folder: $why. It is kept: JoyBrush asks where to save it when you next open it.")
                        return@post
                    }
                    ui.removeCallbacks(leaveNow)   // stay: there is a question to answer
                    stagedToSave = staged.path
                    if (inFront) askWhereForStaged(why) else whenInFront += { askWhereForStaged(why) }
                    return@post
                }
                val said = (listOf("$words to your Joy Creator folder") + warnings).joinToString(". ")
                val show = cc.joycreator.joybrush.android.board.FolderExport.notice
                if (destroyed || show == null) cc.joycreator.joybrush.android.chrome.JbPopups.note(app, said) else show(this, said, rel)
            }
        }
    }

    /** The folder would not take a finished export: Android's save screen, so it is not thrown away. */
    private fun askWhereForStaged(why: String?) {
        val staged = stagedToSave?.let { File(it) }?.takeIf { it.isFile } ?: return
        if (why != null) toast("Couldn't put it in your Joy Creator folder: $why. Choose where to save it instead. Your drawing is safe.")
        val type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(staged.extension.lowercase(Locale.US))
        launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(type ?: "application/octet-stream").putExtra(Intent.EXTRA_TITLE, staged.name), REQUEST_SAVE_STAGED)
    }

    private fun saveStaged(uri: Uri?) {
        val staged = stagedToSave?.let { File(it) }?.takeIf { it.isFile } ?: return
        stagedToSave = null
        if (uri == null) {
            cc.joycreator.joybrush.android.board.FolderExport.discard(staged)
            toast("Not saved. Your drawing is safe, so export it again whenever you like.")
            return
        }
        val resolver = applicationContext.contentResolver
        fileIo.execute {
            val problem = try {
                exportNote.begin(uri)
                cc.joycreator.joybrush.android.board.ExportWrite.write(staged,
                    { resolver.openOutputStream(uri, "wt")?.also { exportNote.writing(uri, staged.length()) } },
                    { cc.joycreator.joybrush.android.board.ExportNote.sizeOf(resolver, uri) },
                    { android.provider.DocumentsContract.deleteDocument(resolver, uri) }, exportNote.before(uri))
                null
            } catch (e: Exception) {
                e.message ?: "it could not be written"
            } finally { exportNote.end(uri) }
            if (problem == null) cc.joycreator.joybrush.android.board.FolderExport.discard(staged)
            ui.post {
                if (problem == null) toast("Saved where you chose.")
                else { stagedToSave = staged.path; askWhereForStaged(problem) }
            }
        }
    }

    /** `Joy Brush 2026-09-28 2311.joybrush` — the default name the picker opens with. */
    private fun copyName(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US).format(Date())
        return "Joy Brush $stamp.joybrush"
    }

    /**
     * Pauses the GL thread, if the screen leaving still owes it one. Called from the snapshot that
     * was asked for on the way out, from the snapshot failing, and from the timeout — never from
     * onPause itself, which is the whole point.
     */
    private fun pauseViewNow() {
        if (!viewPausePending) return
        viewPausePending = false
        ui.removeCallbacks(pauseView)
        canvas.onPause()
    }

    /** Also when this screen has just closed: it is said once, and where the person is then. */
    private fun sayOthersKept() = cc.joycreator.joybrush.android.chrome.JbPopups.note(applicationContext, WorkingSaveNotice.OTHERS_KEPT)

    private fun toast(message: String) {
        // The app's banner (UI-DIALOGS bridge), its kind read from the sentence. No technical errors ever shown
        // (JoyBrush's three bars): JbPopups drops an exception's own text for the person and keeps it in the log.
        cc.joycreator.joybrush.android.chrome.JbPopups.note(this, message)
    }

    // ── Select (JB-5.20e): the tool on the canvas, backed by the editable lines (NATIVE_LINES_V1) ──
    //
    // The canvas's own tool slot belongs to the SelectController for good; whether Select is the tool IN THE HAND is
    // [selectInHand]. With a brush in the hand only the S Pen button selects and the pen paints. Lines lift live, paint lifts
    // through the canvas (G9, 12-05); a brush stroke landing inside a paint selection paints only inside it (H4, SEL-c,
    // 12-11). While a selection is up the rest fades toward the paper (G7, SEL-d, 12-11); the ring's Bend bends lines (G12, SEL-e).

    /** The strip's Select is the tool in the hand (the brush buttons then show unchosen). */
    private var selectInHand = false

    /** JB-2.06b: the strip's paint bucket is the tool in the hand: a tap on the canvas fills the closed shape there. */
    private var fillInHand = false
    private val restingFingers = cc.joycreator.joybrush.android.select.RestingFingers()
    private fun leaveFill() {
        leaveClone()   // GOTO-e: whatever puts the bucket down puts clone / heal down too (a brush, Select, a held tool)
        if (!fillInHand) return
        fillInHand = false
        if (::strip.isInitialized) strip.showFill(shown = true, chosen = false)
    }

    // ── GOTO-e clone and heal: the button in the hand, its settings, the source point and what a stroke does ──

    private var cloneInHand = false
    private var cloneSource: Pair<Float, Float>? = null
    /** The source's distance from the first point of the stroke being brushed (fixed while it lasts, as in every clone stamp). */
    private var cloneOffset: Pair<Double, Double>? = null
    private var cloneMarks: cc.joycreator.joybrush.android.heal.CloneMarksView? = null
    private var cloneSettings = cc.joycreator.joybrush.android.heal.CloneSettings()
        set(value) { field = value; prefs.edit().putString(PREF_CLONE, value.encode()).apply() }
    private var cloneLoaded = false
    /** The clone / heal tool in the canvas's chain (behind the bucket, in front of Select's tool). */
    private var cloneTool: cc.joycreator.joybrush.androidkit.tools.CloneTool? = null

    private fun loadCloneSettings() {
        if (cloneLoaded) return
        cloneLoaded = true
        cloneSettings = cc.joycreator.joybrush.android.heal.CloneSettings.decode(prefs.getString(PREF_CLONE, null))
    }

    private fun takeFill() {
        if (fillInHand) return
        if (selectInHand) leaveSelect()
        leaveClone()
        fillInHand = true
        strip.showFill(shown = true, chosen = true)
        applyTool()
    }

    private fun takeClone() {
        if (selectInHand) leaveSelect()
        if (fillInHand) { fillInHand = false; strip.showFill(shown = true, chosen = false) }
        endSelection()
        cloneInHand = true
        strip.showClone(shown = true, chosen = true)
        cloneSource?.let { (x, y) -> cloneMarks?.showSource(x, y) }
        applyTool()
    }

    private fun leaveClone() {
        if (!cloneInHand) return
        cloneInHand = false
        cloneMarks?.hidePath(); cloneMarks?.hideSource()
        if (::strip.isInitialized) strip.showClone(shown = true, chosen = false)
    }

    private fun openCloneSettings(anchor: View) {
        loadCloneSettings()
        val view = cc.joycreator.joybrush.android.heal.CloneSettingsView(kit, cloneSettings) { cloneSettings = it }
        popovers.show(view, anchor, Popovers.Side.BESIDE, widthDp = 260f)
    }

    private fun cloneSourceSet(x: Float, y: Float) {
        loadCloneSettings()
        cloneSource = x to y
        cloneMarks?.showSource(x, y)
        if (cloneSettings.mode == cc.joycreator.joybrush.android.heal.CloneSettings.Mode.SPOT) {
            cloneSettings = cloneSettings.copy(mode = cc.joycreator.joybrush.android.heal.CloneSettings.Mode.CLONE)
            toast("Source set, and the brush is Clone now (Spot heal needs no source). Brush where the copy should go.")
        } else toast("Source set. Brush where the copy should go.")
    }

    private fun clonePath(points: List<Pair<Double, Double>>, done: Boolean) {
        loadCloneSettings()
        val s = cloneSettings
        val marks = cloneMarks
        val src = cloneSource
        if (s.needsSource && src == null) {
            marks?.hidePath()
            if (done) toast("Long-press where to copy from first; then brush.")
            return
        }
        if (cloneOffset == null && src != null && points.isNotEmpty()) cloneOffset = (src.first - points[0].first) to (src.second - points[0].second)
        val offset = if (s.needsSource) cloneOffset else null
        if (!done) { marks?.showPath(points, offset, s.radius); return }
        marks?.hidePath()
        cloneOffset = null
        val o = offset ?: (0.0 to 0.0)
        canvas.cloneStroke(points, s.radius, o.first, o.second, s.hardness,
            heal = s.mode == cc.joycreator.joybrush.android.heal.CloneSettings.Mode.HEAL,
            spot = s.mode == cc.joycreator.joybrush.android.heal.CloneSettings.Mode.SPOT)
        // the source moves with the stroke, as it does in every clone stamp: the next stroke goes on from where this one ended
        if (s.needsSource && src != null && points.isNotEmpty()) {
            val last = points.last()
            val next = (last.first + o.first).toFloat() to (last.second + o.second).toFloat()
            cloneSource = next
            marks?.showSource(next.first, next.second)
        }
    }
    // ── GOTO-a gradient fill: the bucket's settings, its drag line, and where a gradient goes ──

    /** What the bucket lays, as it was last left: read from what was kept the first time anything asks. */
    private var bucketSettings: cc.joycreator.joybrush.android.fill.BucketSettings
        get() = bucketNow ?: cc.joycreator.joybrush.android.fill.BucketSettings.decode(prefs.getString(PREF_BUCKET, null)).also { bucketNow = it }
        set(value) { bucketNow = value; prefs.edit().putString(PREF_BUCKET, value.encode()).apply() }
    private var bucketNow: cc.joycreator.joybrush.android.fill.BucketSettings? = null
    private var gradientAxis: cc.joycreator.joybrush.android.fill.GradientAxisView? = null

    private fun openBucketSettings(anchor: View) {
        val view = cc.joycreator.joybrush.android.fill.BucketSettingsView(kit, bucketSettings, canvas.strokeColor,
            changed = { bucketSettings = it; openBucketSettings(anchor) },
            pickColour = { i, now -> openSelectionColour(anchor, now) { c -> bucketSettings = bucketSettings.withExtraAt(i, c); openBucketSettings(anchor) } },
            addColour = { last -> openSelectionColour(anchor, last) { c -> bucketSettings = bucketSettings.withExtra(c); openBucketSettings(anchor) } },
        )
        popovers.show(view, anchor, Popovers.Side.BESIDE, widthDp = 260f)
    }

    /** The paint selection a gradient fills instead of the shape or page, when one is up. */
    private fun gradientSelection(): cc.joycreator.joybrush.androidkit.select.SelectTool? =
        selection?.tool?.takeIf { it.canFill }

    /** A plain tap with a gradient bucket: the gradient is laid over what is filled (selection, page or the shape). */
    private fun gradientTap(x: Float, y: Float) {
        val s = bucketSettings
        val brush = canvas.strokeColor
        val sel = gradientSelection()
        val box = sel?.boxDoc
        when {
            sel != null && box != null -> {
                val xs = floatArrayOf(box[0], box[2], box[4], box[6]); val ys = floatArrayOf(box[1], box[3], box[5], box[7])
                val l = xs.minOrNull()!!.toInt(); val t = ys.minOrNull()!!.toInt()
                val r = cc.joycreator.joybrush.core.doc.RectPx(l, t, maxOf(1, xs.maxOrNull()!!.toInt() - l), maxOf(1, ys.maxOrNull()!!.toInt() - t))
                if (!sel.fill(brush, s.shadeOver(brush, r))) selectUi.say("Nothing to fill there.")
            }
            s.area == cc.joycreator.joybrush.android.fill.BucketSettings.Area.LAYER -> canvas.fillPage { b -> s.shadeOver(brush, b) }
            else -> canvas.tapFill(x, y) { b -> s.shadeOver(brush, b) }
        }
    }

    /** A drag with a gradient bucket: colour 1 where it started, the last colour where it lifted. */
    private fun gradientDrag(x0: Float, y0: Float, x1: Float, y1: Float) {
        val s = bucketSettings
        val brush = canvas.strokeColor
        val shade = s.shadeAlong(brush, x0, y0, x1, y1)
        val sel = gradientSelection()
        when {
            sel != null -> if (!sel.fill(brush, shade)) selectUi.say("Nothing to fill there.")
            s.area == cc.joycreator.joybrush.android.fill.BucketSettings.Area.LAYER -> canvas.fillPage { shade }
            else -> canvas.tapFill(x0, y0) { shade }
        }
    }

    private var selection: SelectController? = null
    private var selectionHost: CanvasSelectionHost? = null
    private var lastActiveLayer: String? = null

    private fun setUpSelect(root: FrameLayout) {
        val host = CanvasSelectionHost(JbHostCanvas(canvas), selectUi)
        selectionHost = host
        val controller = SelectController(kit, root, canvas, host, popovers, selectApp(host))
        selection = controller
        controller.attach()
        // The strip opens with a brush in hand, so the tool must too: SelectTool starts with Select in hand, which would
        // swallow the first pen strokes after opening until a brush was tapped (found by the device matrix, 2026-10-18).
        controller.selectToolInHand = selectInHand
        // Lines that changed from outside the tool (a stroke, an undo, a drawing opened): keep surviving selected lines,
        // drop missing ones, and refit the box. The tool's own edits are already in the host's lists, so they pass.
        canvas.onLinesChanged = { SelectionSync.afterLinesChanged(controller.tool, host) }
        // The whole-line eraser (owner 11-27, Concepts' stroke eraser) stands in front of Select's tool: it takes a stroke
        // only while that eraser is in the hand and hands everything else (the pen button's lasso, hover) to Select.
        val axis = cc.joycreator.joybrush.android.fill.GradientAxisView(kit) { canvas.view }
        gradientAxis = axis
        root.addView(axis, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val bucket = cc.joycreator.joybrush.androidkit.tools.TapFillTool(
            inHand = { fillInHand },
            onTap = { x, y -> if (bucketSettings.gradient) gradientTap(x, y) else canvas.tapFill(x, y) },
            next = { cloneTool },
            drags = { bucketSettings.gradient },
            onDrag = { x0, y0, x1, y1, done ->
                if (done) { axis.hide(); gradientDrag(x0, y0, x1, y1) }
                else axis.show(x0, y0, x1, y1, bucketSettings.colours(canvas.strokeColor))
            },
            onDragCancel = { axis.hide() },
        )
        val marks = cc.joycreator.joybrush.android.heal.CloneMarksView(kit) { canvas.view }
        cloneMarks = marks
        root.addView(marks, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val cloner = cc.joycreator.joybrush.androidkit.tools.CloneTool(
            inHand = { cloneInHand },
            onSource = ::cloneSourceSet,
            onPath = ::clonePath,
            onCancel = { cloneOffset = null; marks.hidePath() },
            next = { selection?.tool },
            spacingDoc = { (cloneSettings.radius / 4).coerceAtLeast(1.0) },
        )
        cloneTool = cloner
        canvas.tool = cc.joycreator.joybrush.androidkit.select.StrokeEraserTool(
            host = { selectionHost },
            inHand = ::lineEraserInHand,
            radiusDoc = { (tools.current?.sizePx ?: 40f) / 2f },
            next = { bucket },
            fingersErase = { canvas.fingersDraw },
            say = { selectUi.say(it) },
            mode = { LINE_ERASERS[tools.current?.brushId] ?: cc.joycreator.joybrush.core.vector.InkEraseMode.WHOLE_STROKE },
        )
        strip.showSelect(shown = true, chosen = false)
        strip.showFill(shown = true, chosen = fillInHand)
        strip.showClone(shown = true, chosen = cloneInHand)
        strip.showText(true)   // GOTO-d: plain letters need no TextLab; its looks join them when the app gives them
    }

    /**
     * JB-TEXT (W1-P037): the Text button. The words TextLab draws land on the active layer as ONE undo step and become the
     * selection, with Select in the hand so its box moves and sizes them.
     */
    private fun openText() {
        popovers.close()
        textTool().open()
    }

    /** GOTO-d: the Text tool, with the ways it puts words down (old: onto this layer; editable: a text layer of its own). */
    private fun textTool() = cc.joycreator.joybrush.android.text.TextTool(this, kit, canvas, place@{ clip ->
            val sel = selection ?: return@place false
            takeSelectToPlace()
            sel.placePaint(clip).also { if (!it) handBackAfterPlacing(nothingPlaced = true) }
        }, ::placeWordsLayer, { endSelection() }, { words ->
            // The app's banner: Select's own note only shows with a selection on screen, and a look that could not be
            // drawn left no word at all (P037, owed-checks run 48602538765).
            cc.joycreator.joybrush.android.chrome.JbPopups.note(this, words)
        }, {
            val from = IntArray(2).also { canvas.getLocationOnScreen(it) }
            (strip.bars + column).filter { it.isShown && it.width > 0 && it.height > 0 }.map { v ->
                val at = IntArray(2).also { v.getLocationOnScreen(it) }
                android.graphics.Rect(0, 0, v.width, v.height).apply { offset(at[0] - from[0], at[1] - from[1]) }
            }
        })

    /** GOTO-d: [clip] on a NEW text layer called [name] that keeps [recipe], selected, ONE undo press; false = refused (said). */
    private fun placeWordsLayer(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, name: String, recipe: cc.joycreator.joybrush.core.text.TextRecipe): Boolean {
        val sel = selection ?: return false
        endSelection()
        takeSelectToPlace()
        canvas.beginUndoGroup()
        var placed = false
        try {
            if (canvas.addLayer()) {
                val id = canvas.activeLayerId
                canvas.renameLayer(id, name)
                // the words are recorded BEFORE the paste: a layer change while the pasted paint floats drops it
                canvas.setLayerText(id, recipe)
                placed = sel.placePaint(clip)
                if (!placed) canvas.setLayerText(id, null)
            } else toast("No room for another layer, so the words weren't placed.")
        } finally { canvas.endUndoGroup("text-place-${System.nanoTime()}") }
        if (!placed) handBackAfterPlacing(nothingPlaced = true)
        return placed
    }

    /** The "Whole lines" eraser is the tool in the hand: a stroke takes away whole editable lines, as one step. */
    private fun lineEraserInHand(): Boolean =
        !selectInHand && !fillInHand && !cloneInHand && tools.active == ToolSlot.ERASER && tools.current?.brushId in LINE_ERASERS

    /** What the host needs of this screen. */
    private val selectUi = object : HostUi {
        override fun say(text: String, action: String?, onAction: (() -> Unit)?) {
            val s = selection
            // Without a selection the note still keeps its action (the point editor's Undo): the app's banner pill.
            if (s != null) s.showToast(text, action, onAction)
            else cc.joycreator.joybrush.android.chrome.JbPopups.note(this@JoyBrushActivity, text, action = action, onAction = onAction?.let { Runnable(it) })
        }

        override fun penButtonTap(x: Float, y: Float) {
            // R42: the S Pen button's tap action. The eyedropper is the default and the only action this screen has.
            if (canvas.penButtons.tapActionFor(PenButton.bit(PenButton.BIT_STYLUS_PRIMARY)) != PenAction.EYEDROPPER) return
            canvas.sampleAt(x, y) { argb -> canvas.colorArgb = argb; canvas.onColorPicked?.invoke(argb) }
        }

        override fun overlaysChanged() { selection?.tool?.listener?.overlayChanged() }

        // An edit the tool was told had worked did not: it re-reads the lines so its box shows where they really are.
        override fun editRefused(message: String) { selection?.tool?.let { SelectionSync.afterRefusedEdit(it) } }

        override fun log(note: String) { android.util.Log.w("JoyBrushSelect", note) }
    }

    /** What only this screen knows or owns, for the controller. */
    private fun selectApp(host: CanvasSelectionHost) = object : SelectController.App {
        override fun paperArgb(): Int = canvas.paperArgb

        override fun openColour(anchor: View, current: Int, onPicked: (Int) -> Unit) = openSelectionColour(anchor, current, onPicked)

        override fun openLineBrushes(anchor: View, onPicked: (String) -> Unit) = pickLineBrush(host, onPicked)

        override fun brushIcon(brushId: String): JbIcon = if (host.brushOf(brushId)?.blend == "erase") JbIcon.ERASER else JbIcon.BRUSH
        override fun brushArt(brushId: String): String? = host.brushOf(brushId)?.let {
            cc.joycreator.joybrush.android.chrome.JbArt.category(cc.joycreator.joybrush.core.chrome.BrushShelf.kindOf(it))
        }

        override fun placeWords(clip: cc.joycreator.joybrush.androidkit.select.PaintClip): Boolean {
            val words = clip.words ?: return false
            return placeWordsLayer(clip, cc.joycreator.joybrush.android.text.TextTool.layerName(words.words), words)
        }

        override fun newLineId(): String = host.newLineId()

        override fun selectionIs(there: Boolean) = if (there) placing.holding() else handBackAfterPlacing()

        override fun copySelection(selection: SelectionState.Selection) = copyLines(selection, cut = false)

        override fun cutSelection(selection: SelectionState.Selection) = copyLines(selection, cut = true)

        /** Copy (and for [cut], then delete the same lines as one step, only once the copy is safely held). */
        private fun copyLines(selection: SelectionState.Selection, cut: Boolean) {
            val lines = selection as? SelectionState.Lines ?: run {
                selectUi.say(if (cut) "Paint selections can't be cut yet." else "Paint selections can't be copied yet."); return
            }
            val selected = host.visibleLines().filter { it.address in lines.ids }
            if (selected.size != lines.ids.size) { selectUi.say("Those lines changed. Tap again to choose."); return }
            val sourceCanvas = canvas
            val epoch = sourceCanvas.lineEditEpoch
            val benchCopyStillActive = activeBench?.selectCopyGuard
            if (benchCopyStillActive?.invoke() == false) return
            sourceCanvas.requestLineCopy(sourceCanvas.lineSnapshot, selected.map {
                cc.joycreator.joybrush.core.stroke.AddressedStroke(it.address, it.record)
            }) { result ->
                if (isFinishing || isDestroyed || canvas !== sourceCanvas || sourceCanvas.lineEditEpoch != epoch ||
                    benchCopyStillActive?.invoke() == false)
                    return@requestLineCopy
                when (result) {
                    is cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Ready -> {
                        if (!LineSelectionClipboard.accept(result.payload)) {
                            selectUi.say(if (cut) "Those lines couldn't be cut. Nothing was taken away." else "Those lines couldn't be copied.")
                            return@requestLineCopy
                        }
                        val points = selected.flatMap { it.record.samples }
                        LineSelectionClipboard.fromPage = points.any { cc.joycreator.joybrush.android.select.PastePlace.onPage(it.x, it.y, canvas.pageRect) }
                        // As copied paint: other apps get a picture of them (or, before 12-23, whatever had been copied earlier).
                        canvas.linePicture(lines.ids) { tiles ->
                            cc.joycreator.joybrush.android.select.SystemPaintClipboard.offerLines(this@JoyBrushActivity, tiles.orEmpty())
                        }
                        // Delete only the lines that were copied, and only if they are still the selection.
                        val gone = cut && cc.joycreator.joybrush.android.select.SelectionSync.cutAfterCopy(this@JoyBrushActivity.selection?.tool, lines.ids)
                        val said = { paint: Boolean ->
                            if (cut && !gone) selectUi.say("Lines copied, but they changed, so nothing was taken away.")
                            else selectUi.say(when {
                                !paint -> "Lines ${if (cut) "cut" else "copied"}. Paste now, or later from Select settings or More."
                                cut -> "Lines cut. The paint inside the loop stayed."
                                else -> "Lines copied. The paint inside the loop wasn't: tap Paint, then Copy."
                            }, "Paste") { this@JoyBrushActivity.selection?.pasteCopiedLines() }
                        }
                        val loop = lines.loop
                        if (loop == null) said(false)
                        else canvas.paintInside(cc.joycreator.joybrush.core.select.SelectionMask.polygon(loop)) { if (!destroyed) said(it) }
                    }
                    is cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused -> selectUi.say(result.message)
                }
            }
        }

        override fun restyleRing(on: Boolean, pulse: Boolean) = strip.setSelectionRestyle(on, pulse)

        override fun paintMakesLines(): Boolean = canvas.editableLines

        override fun setPaintMakesLines(on: Boolean) = setEditableLines(on)

        // G15: a thumb resting anywhere while the pen scrubs the count adds, as the + chip does.
        override fun hasRestingThumbForCount(): Boolean = restingFingers.count > 0
    }

    /** K25: the current brush's flag, also used by the brush sheet and badge; no global fallback. */
    private fun setEditableLines(on: Boolean) {
        if (!BrushLinePreferences.canSwitch(canvas.preset)) return
        if (canvas.editableLines == on) return
        canvas.editableLines = on
        BrushLinePreferences(prefs).set(canvas.preset, on)
        showStripModeMarks(tunedBrushes())
        toast(if (on) "This brush keeps eligible strokes as editable lines" else "This brush paints pixels")
    }

    /** JBO-11: the brush the Brush button holds. With the smudge or eraser in hand the button wore that tool's picture, so the pen was nowhere. */
    private var brushOnButton: cc.joycreator.joybrush.core.brush.BrushPreset? = null

    /** Each strip tool's lines-or-pixels mark, from the brush that slot holds (owner, 11-27: always know). */
    private fun showStripModeMarks(library: List<cc.joycreator.joybrush.core.brush.BrushPreset>) {
        if (!::strip.isInitialized) return   // the switch can be set before the chrome is built; applyTool marks it then
        brushOnButton = tools.presetIn(ToolSlot.BRUSH, library)
        val linePrefs = BrushLinePreferences(prefs)
        strip.setMakesLines(tools.slots.mapValues { (_, state) ->
            library.firstOrNull { it.id == state.brushId }?.let { linePrefs.enabled(it) }
        })
    }

    private fun linesSelected(): Boolean = selection?.tool?.selection is SelectionState.Lines

    private fun leaveSelect() {
        placing.forget()
        selectInHand = false
        selection?.selectToolInHand = false
        strip.showSelect(shown = true, chosen = false)
    }

    /** Layer changes, opening a drawing and Clear also discard any deleted selection remembered for Undo. */
    private fun endSelection() {
        selection?.tool?.end()
    }

    /**
     * A pen stroke ends a LINE selection (D12). The spec keeps a PAINT selection so the brush paints only inside it,
     * but no brush reads that clip yet (SELECT_PIXELS P2+, engine work), so the ants stayed while the stroke went
     * straight through them: a promise the canvas did not keep. Until the clip is wired, a stroke ends a paint
     * selection too (11-27). When it is wired, end only [SelectionState.Lines] here again.
     */
    private fun endLineSelection() {
        selection?.tool?.let { if (it.selection is SelectionState.Lines || !PAINT_CLIP_WIRED) it.end() else it.putDownPaint() }
    }

    private fun recolourSelection(argb: Int) {
        selection?.tool?.let { it.recolour(argb); it.listener?.selectionChanged() }
    }

    /** K8/K22: the strip's Brush button, while lines are selected, re-brushes them. */
    private fun restyleSelectionBrush() {
        val host = selectionHost ?: return
        pickLineBrush(host) { id -> selection?.tool?.let { it.rebrush(id); it.listener?.selectionChanged() } }
    }

    /**
     * The line brushes (the ones an editable line can wear) in the brush drawer. A pick is frozen into the drawing (an
     * identical copy there is reused) and [onPicked] gets the id the line will name it by. The brush comes as the person
     * last had it in the hand: its remembered size and opacity.
     */
    /** JB-5.20e D25: the swap list draws the selected lines (first by seq) on this drawing's paper and rings the brushes they use. */
    private fun swapLook(host: CanvasSelectionHost): BrushDrawerView.Swap? {
        val ids = (selection?.tool?.selection as? SelectionState.Lines)?.ids ?: return null
        val records = host.activeLines().filter { it.address in ids }.map { it.record }.sortedBy { it.seq }
        val first = records.firstOrNull() ?: return null
        // Matched by NAME: a line's brush is a frozen copy with its own id, so its id never equals the library's. If a frozen
        // brush ever keeps its source id, match on that instead.
        val inUse = records.mapNotNull { host.brushOf(it.brushId)?.name }.toSet()
        return BrushDrawerView.Swap(first.colorArgb, canvas.paperArgb, { it.name in inUse },
            "Only brushes that keep lines editable are shown.")
    }

    private fun pickLineBrush(host: CanvasSelectionHost, onPicked: (String) -> Unit) {
        val library = LineBrushes.forPicker(tunedBrushes())
        if (library.isEmpty()) { toast("No brush in the library can be kept as a line yet."); return }
        val drawer = BrushDrawerView(kit, library, BrushShelf.Kind.ALL, null, onPick = { picked ->
            popovers.close()
            val memory = tools.slots.values.firstOrNull { it.brushId == picked.id }
            val brush = ToolMemory.sized(picked, memory?.sizePx ?: picked.size.base, memory?.opacity ?: picked.opacity.base)
            val id = try { host.freezeBrush(brush) } catch (e: Exception) { null }
            if (id != null) onPicked(id) else toast("That brush can't be kept as a line.")
        }, previews = brushPreviews, editableLines = { BrushLinePreferences(prefs).enabled(it) }, swap = swapLook(host))
        // The drawer is see-through: the selection's row and bar step aside while it is open (D25).
        selection?.coveredBySheet(true)
        popovers.showSheet(drawer, maxWidthDp = 600f, alignEnd = placement.edge == StripPlacement.Edge.RIGHT,
            onClosed = { selection?.coveredBySheet(false) })
    }

    /**
     * The colour wheel for the selected lines: the same wheel as the strip's, but it changes nothing while it turns. The
     * colour the person settles on is applied ONCE, when the panel closes (one press, one undo step); "More colours…" applies
     * what the full picker's Set returns.
     */
    private fun openSelectionColour(anchor: View, before: Int, onPicked: (Int) -> Unit) {
        var now = before
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val pair = ColourPairView(kit, before) { now = before; popovers.close() }
        val hsv = FloatArray(3)
        Color.colorToHSV(before, hsv)
        val wheel = ColorWheelView(this).apply {
            setHsb(hsv[0], hsv[1], hsv[2])
            kit.label(this, "Colour wheel — turn the ring for the hue, move in the triangle for how rich and how light")
            setListener { h, s, b ->
                now = Color.HSVToColor(floatArrayOf(h, s, b))
                pair.now = now
            }
        }
        box.addView(wheel, LinearLayout.LayoutParams(dp(WHEEL_DP), dp(WHEEL_DP)))
        box.addView(pair, LinearLayout.LayoutParams(dp(WHEEL_DP) - dp(24), dp(22)).apply { topMargin = dp(8) })
        box.addView(kit.oneLine(menuRow("More colours…", "Open the full colour picker: sliders, hex, and saved colours") {
            // Opens on what the wheel showed (already applied as its panel closed), not on the colour before it.
            ColorPickerDialog.show(this, "Colour", now, false, { _ -> }, { picked -> if (picked != null) onPicked(picked) })
        } as TextView, WHEEL_DP.toFloat()))
        popovers.show(box, anchor, Popovers.Side.BESIDE, onClosed = { if (now != before) onPicked(now) })
    }

    // ── the hidden pen diagnostics (JB-0.06) ─────────────────────────────────

    private fun toggleDiagnostics() {
        diagShown = !diagShown
        diagBox.visibility = if (diagShown) View.VISIBLE else View.GONE
        if (diagShown) diag.reset()
    }

    private fun copyReport() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("JoyBrush pen diagnostics", diag.report()))
    }

    // ── view helpers (the diagnostics panel keeps its plain pills) ──────────

    private fun pillButton(label: String, description: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = pill()
            setPadding(dp(16), 0, dp(16), 0)
            contentDescription = description
            ViewCompat.setTooltipText(this, description)
            setOnClickListener { action() }
        }

    private fun pill(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(40).toFloat()
        setColor(OVERLAY_FILL)
        setStroke(dp(1), OVERLAY_RING)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun hidePhoneBars() {
        val bars = WindowInsetsControllerCompat(window, window.decorView)
        bars.hide(WindowInsetsCompat.Type.systemBars())
        bars.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    /** JBO-2: a pop-up, the keyboard or another screen brings the phone's bars back; without this they stayed and pushed the controls down. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hidePhoneBars()
    }

    /**
     * The canvas is deliberately full-bleed; only the overlay layer steps aside of the cutout and
     * the (transient) system bars, so no button ever lands under the punch-hole.
     */
    private fun goFullScreen(overlays: View) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hidePhoneBars()

        ViewCompat.setOnApplyWindowInsetsListener(overlays) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            // The navigation bar counts even while hidden: it slides back over the edge on a swipe or the Back
            // key, and until it fades taps there go to it. Without this the bottom-corner tilt pad's toggle and,
            // sideways, Joybot (the menu's only door) sat under it (UI-JBRAND emulator).
            val nav = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())
            view.setPadding(maxOf(safe.left, nav.left), safe.top, maxOf(safe.right, nav.right), maxOf(safe.bottom, nav.bottom))
            insets
        }
    }

    // ── the brush lab (JB-1.21) ───────────────────────────────────────────────
    //
    // A development door, not a feature: `tools/brushlab_push.sh` pushes a brush folder the person
    // is editing on a PC, and the watcher hands every changed one straight to the view. Debuggable
    // builds ONLY, because in any other build this would let a file that reached the device's app
    // folder swap the brush under somebody's hand, invisibly. There is nothing to see in a release
    // build and nothing to turn off.

    private var brushLab: BrushHotReload? = null

    /**
     * Starts watching `<external files>/joybrush/lab` for edited `brush.json` files. Does nothing
     * outside a debuggable build, and nothing if the device will not give us an app folder.
     */
    private fun startBrushLab() {
        if (brushLab != null) return
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val labDir = getExternalFilesDir(BrushHotReload.LAB_DIR) ?: return
        brushLab = BrushHotReload(
            labDir,
            { preset ->
                // Straight onto the view, with no undo step and no GL round trip: the person is
                // mid-session, judging a brush, and a brush is not drawing content.
                canvas.preset = preset
                canvas.editableLines = BrushLinePreferences(prefs).enabled(preset)
                toast("Reloaded ${preset.name}")
            },
            { file, problems ->
                // The preset is NOT touched here, so the brush that was working is still the one on
                // screen — the whole point of reporting the problem rather than loading half a file.
                toast("Lab brush ${file.parentFile?.name ?: file.name} — ${problems.first()}")
            },
        )
        brushLab?.start()
    }

    /** Stops the watcher. Safe to call when it was never started, which is every release build. */
    private fun stopBrushLab() {
        brushLab?.stop()
        brushLab = null
    }
}

/** The brush button drag's words under the readout (owner, 12-04): what the other direction does. */
private const val BRUSH_DRAG_SIZE_HINT = "Sideways onto the drawing: pick a colour"
private const val BRUSH_DRAG_COLOUR_HINT = "Lift on the drawing to take its colour · back for size"
