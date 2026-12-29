package cc.joycreator.joybrush.android.bench

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.UnibrushResources
import cc.joycreator.joybrush.androidkit.bench.FrameStats
import cc.joycreator.joybrush.androidkit.bench.StrokeReplay
import cc.joycreator.joybrush.core.brush.BrushPreset

/**
 * Debug-only stroke replay benchmark (LEAD_PLAN_20261010 step 3). Started over adb through the debug build's
 * `JoyBrushBenchActivity`, never from the UI:
 *
 *     adb shell am start -n com.fadcam.beta/com.fadcam.joybrush.JoyBrushBenchActivity \
 *         --es jb_bench "fastC,scribble" --es jb_bench_brushes "ink,media:dry:Proto" --ei jb_bench_runs 3
 *
 * A Unibrush mode, which the app keeps hidden, is asked for as `unibrush:<slug>` (`unibrush:soft`, `unibrush:texture`, ...).
 *
 * Results go to logcat, tag [TAG], one line per run plus a `done` line. In bench mode the screen opens a fresh,
 * unsaved drawing and never restores or writes the working file (the activity's job), so the person's drawing is
 * never touched.
 */
class BenchRunner(private val canvas: JbCanvasView, private val spec: Spec,
    private val clips: cc.joycreator.joybrush.android.board.BoardRuntimeController? = null,
    /** The lifecycle gate's steps that only the screen can do (`recreate`, `cover`); none outside it. */
    private val life: ((String) -> Unit)? = null,
    /** The `words` case needs the screen's own Text button, Select and export. */
    private val wordsScreen: WordsBench.Screen? = null,
    private val penScreen: PenButtonBench.Screen? = null,
    private val finished: () -> Unit) {
    // The atlas switch is process-wide: a run that changed it puts it back, so the app after a bench draws as shipped.
    private val atlasBefore = canvas.mediaAtlasEnabled
    private val coarseBefore = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.coarseWaterDefault
    private val fastPaintBefore = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.fastPaintDefault
    private val quickTiltBefore = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.quickTiltDefault
    private val poolRatesBefore = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.poolRatesDefault
    private val coarseRunBefore = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.coarseRunDefault
    private val rowsBefore = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.atlasRowPasses
    private val jobsBefore = canvas.mediaWaterJobs
    private val budgetBefore = canvas.mediaBudgetBytes
    private val editableLinesBefore = canvas.editableLines
    private val pngsBefore = canvas.brushPngs
    private val linesBefore = canvas.editableLines
    // Every refusal a run meets, in the log beside its frames (the canvas tells the person in words; the bench counts them).
    private val refusedBefore = canvas.onRefused.also { prior -> canvas.onRefused = { m -> Log.i(TAG, "refused: $m"); prior?.invoke(m) } }
    private val onDone: () -> Unit = {
        if (spec.atlas != null) canvas.mediaAtlasEnabled = atlasBefore
        cc.joycreator.joybrush.core.media.PasteSpacing.fixed = null
        cc.joycreator.joybrush.core.media.DryThin.share = cc.joycreator.joybrush.core.media.DryThin.SHARE
        cc.joycreator.joybrush.core.media.PasteHeap.every = cc.joycreator.joybrush.core.media.PasteHeap.EVERY
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.pasteBands = 8
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.stepsAtOnce = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.STEPS_AT_ONCE_SHIPPED
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.hairStepsAtOnce = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.HAIR_AT_ONCE_SHIPPED
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.bladeStepsWide = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.BLADE_WIDE_SHIPPED
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.pairBands = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.PAIR_BANDS_SHIPPED
        if (spec.coarseWater != null) cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.coarseWaterDefault = coarseBefore
        if (spec.fastPaint != null) cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.fastPaintDefault = fastPaintBefore
        if (spec.quickTilt != null) cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.quickTiltDefault = quickTiltBefore
        if (spec.poolRates != null) cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.poolRatesDefault = poolRatesBefore
        if (spec.coarseRun != null) cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.coarseRunDefault = coarseRunBefore
        if (spec.atlasRows != null) cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.atlasRowPasses = rowsBefore
        if (spec.waterJobs != null) canvas.mediaWaterJobs = jobsBefore
        if (spec.mediaBudgetMb != null) { canvas.mediaBudgetHeld = false; canvas.mediaBudgetBytes = budgetBefore }
        if (spec.editableLines != null) canvas.editableLines = editableLinesBefore
        if (spec.dropDry != null) cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasDropDry.on = true
        canvas.brushPngs = pngsBefore
        if (spec.lines != null) canvas.editableLines = linesBefore
        if (spec.parkUnits != null) cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasPark.units = cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasPark.DEFAULT_UNITS
        cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasLeave.parkAll = false
        canvas.onRefused = refusedBefore
        finished()
    }

    class Spec(val cases: List<String>, val brushes: List<String>, val runs: Int, val clear: Boolean, val legacy: Boolean,
               /** Per case (same order as [cases]): the colour to paint it in, or none to keep the brush's. */
               val colors: List<Int> = emptyList(), val slope: FloatArray? = null, val wetness: Int? = null,
               /** Fewer, longer water substeps per frame (4 = shipped): the same simulated time, less accuracy. */
               val wetSubsteps: Int? = null, val holdMs: Long = 0L, val settleMs: Long = 800L,
               /** The `matrix` case ([MatrixBench]): which board kinds (none = all four) and which cell numbers (from..to) to run. */
               val matrixBoards: List<String> = emptyList(), val matrixFrom: Int = 0, val matrixTo: Int = Int.MAX_VALUE,
               /** The owner's watercolour comparison to run with (WaterTest id: today, a, s, flat, flatnr, all); none = as set. */
               val water: String? = null,
               /** The media atlas on or off for this run (`jb_media_atlas`); none = as shipped. */
               val atlas: Boolean? = null,
               /** Every paste stroke at this step spacing (`jb_paste_spacing`, 1 = shipped hops); none = as the phone keeps up. */
               val pasteSpacing: Double? = null,
               /** `jb_paste_heap_every`: a heaping brush draws its heap on one step in this many (PasteHeap.every; shipped 5). */
               val pasteHeapEvery: Int? = null,
               /** `jb_paste_bands`: most bands a paste step is cut into in the atlas (MediaLayerEngine.pasteBands; shipped 8, 1 = whole box). */
               val pasteBands: Int? = null,
               /** `jb_copy_two`: copies into the paint-pair targets fetch only the paint pair (MediaLayerEngine.copyTwo; shipped true). */
               val copyTwo: Boolean? = null,
               /** `jb_band_batch`: a banded paste step's bands as one atlas pass (MediaLayerEngine.bandBatch; shipped true). */
               val bandBatch: Boolean? = null,
               /** `jb_soak_minutes`: how long the `mediaSoak` case paints. */
               val soakMinutes: Double = 30.0,
               /** `jb_hunt_cases`: some of `paintHunt`'s cases (PaintHuntBench); empty = all of them. */
               val huntCases: List<String> = emptyList(),
               /** `jb_steps_at_once`: a blade's steps many at a time (MediaLayerEngine.stepsAtOnce; shipped STEPS_AT_ONCE_SHIPPED). */
               val stepsAtOnce: Boolean? = null,
               /** `jb_hair_at_once`: a hair brush's steps in compute (MediaLayerEngine.hairStepsAtOnce; shipped HAIR_AT_ONCE_SHIPPED). */
               val hairAtOnce: Boolean? = null,
               /** `jb_blade_wide`: a blade's steps as jobs of their own (MediaLayerEngine.bladeStepsWide). */
               val bladeWide: Boolean? = null,
               /** `jb_pair_bands`: banded paste steps pair (MediaLayerEngine.pairBands; shipped PAIR_BANDS_SHIPPED). */
               val pairBands: Boolean? = null,
               /** `jb_gl_binaries`: load shader programs from the app's saved driver binaries (GlProgramBinaries.enabled; shipped true). */
               val glBinaries: Boolean? = null,
               /** Coarse water on or off for this run (`jb_coarse_water`); none = as shipped. */
               val coarseWater: Boolean? = null,
               /** jb_fast_paint: the ⋯ menu's Paint detail for this run (16-bit paint planes); null = as set. */
               val fastPaint: Boolean? = null,
               /** jb_quick_tilt: ATL-e step 1 trial for this run (the bead's slope taken with its blur); null = as set. */
               val quickTilt: Boolean? = null,
               /** jb_pool_rates: ATL-e step 3 trial for this run (still pools step one frame in three); null = as set. */
               val poolRates: Boolean? = null,
               /** jb_coarse_run: W1-MEDa trial for this run (a wash's running water on 2 x 2 cells until it settles); null = as set. */
               val coarseRun: Boolean? = null,
               /** A paste step's passes timed one by one (`jb_paste_detail`). */
               val pasteDetail: Boolean = false,
               /** Paste steps with parts left out, to see what their time goes on (`jb_paste_without`, MediaLayerEngine.pasteWithout). */
               val pasteWithout: Int = 0,
               /** What an empty step costs this phone's graphics (`jb_step_cost`, PasteCostProbe), before the first paste frame. */
               val stepCost: Boolean = false,
               /** The atlas's scattered passes by row (`jb_atlas_rows` 0 one pass, 1 scissor per row, 2 and a flush, shipped); none = as shipped. */
               val atlasRows: Int? = null,
               /** Water jobs in the atlas on or off for this run (`jb_water_jobs`); none = as shipped. */
               val waterJobs: Boolean? = null,
               /** The drawing's media room for this run, MB (`jb_media_budget_mb`): a long session's limit, reached sooner. */
               val mediaBudgetMb: Int? = null,
               /** Dry tiles' water let go between strokes (`jb_drop_dry`); none = as shipped. */
               val dropDry: Boolean? = null,
               /** The water park's size in tiles for this run (`jb_water_park_units`, ATLAS_ROOM_20261023); none = off, as shipped. */
               val parkUnits: Int? = null,
               /** L2 probe: every tile leaving the atlas while water runs waits in the park (`jb_park_all`, MediaAtlasLeave.parkAll). */
               val parkAll: Boolean = false,
               /** How long after the surface the first case starts (`jb_start_ms`): measures a cold first stroke. */
               val startMs: Long = 1500L,
               /** Keep FrameStats through watercolour idle confirmation; opt-in diagnostic tail (`jb_full_tail`). */
               val fullTail: Boolean = false,
               /** Temporary canvas-only editable-lines override (`jb_editable_lines`); never writes preferences. */
               val editableLines: Boolean? = null,
               /** Select evidence identity; the host ignores all other runs in logcat. */
               val selectRunId: String = "",
               /** Every oil brush's stroke ends for this run (`jb_paste_ends` "brush" or "cut"); none = the brush's own. */
               val pasteEnds: cc.joycreator.joybrush.core.media.EndsMode? = null,
               val pasteTurns: cc.joycreator.joybrush.core.media.TurnMode? = null,
               /** Every oil brush's Covers and Carries for this run (`jb_paste_cover`, `jb_paste_carry`, 0..1); none = the brush's own. */
               val pasteCover: Double? = null, val pasteCarry: Double? = null,
               /** Every oil hair brush's Leans for this run (`jb_paste_force`, 0..1); none = the brush's own. */
               val pasteForce: Double? = null,
               /** `jb_paste_soft`: a blade's softness whatever the brush says (PasteBrush.soft). */
               val pasteSoft: Double? = null,
               /** `jb_paste_vary`: a hair brush's variance whatever the brush says (PasteBrush.vary). */
               val pasteVary: Double? = null,
               /** `jb_paste_taper`: a hair brush's taper whatever the brush says (PasteBrush.taper). */
               val pasteTaper: Double? = null,
               /** `jb_paste_pull`: how much a hair brush or the trowel pulls wet paint along, whatever the brush says (PasteBrush.pull). */
               val pastePull: Double? = null,
               /** Thick paint heaped ahead and squeezed at the sides (`jb_paste_heap`, 0..1; OIL-KNIFE E2). */
               val pasteHeap: Double? = null,
               /** `jb_symmetry`: a radial symmetry of this many copies about the middle of the view (2 = a mirror), for the whole run;
                *  0 = none for the run, whatever the drawing's own guide says (the canvas only: saved settings are never touched). */
               val symmetry: Int? = null,
               /** `jb_keeps_water`: watercolour brushes keep their water between strokes for this run (P035). */
               val keepsWater: Boolean = false,
               /** `jb_ground_pick` (0..1): how readily oil picks up the layer's own pixels for this run (P034); none = as set. */
               val groundPick: Float? = null,
               /** Strokes kept as editable lines on or off for this run (`jb_lines`); none = as the canvas has it. */
               val lines: Boolean? = null,
               /** lineParity: the shaped redraw at the lift fails, to prove the stroke survives it (`jb_lift_fail`). */
               val failLiftRedraw: Boolean = false,
               /** lineParity: the replay stroke drawn (`jb_line_stroke`, a [StrokeReplay] case); DRG-b times "wideWash" big. */
               val lineStroke: String = "slowC",
               /** Atlas A2 ledger probe: the squeezed atlas's slot grid (`jb_atlas_slots` "6x4"); none = 6 x 4, the app's smallest. */
               val atlasSlots: Pair<Int, Int>? = null,
               /** `jb_water_budget_k`: the water's work per frame, thousands of units, instead of the steered budget (calibration). */
               val waterBudgetK: Int? = null,
               /** `jb_wet_sheet`: watercolour on the wet sheet (WetSheet) or the atlas; `jb_sheet_cell`: its cell in document px. */
               val wetSheet: Boolean? = null, val sheetCell: Int? = null,
               /** `jb_bench_zoom`: the view's zoom for the whole run (the strokes stay where they are on the SCREEN). */
               val zoom: Float? = null, val sheetPrintHoldMs: Long = 0L,
               /** `jb_bench_zooms`: the view's zoom for each case in turn ("1,0.6,1"): the view moves between strokes. */
               val zooms: List<Float> = emptyList(),
               /** `jb_sheet_long`: the wet sheet's cells along the screen's long side, whatever the Water detail switch says. */
               val sheetLong: Int? = null,
               /** `jb_sheet_grain`: how strongly the paper's fine grain is worked into the wet sheet's look (WetSheet.grainPrint). */
               val sheetGrain: Double? = null,
               /** `jb_sheet_plain`: the wet sheet's overlay through the plain tile shader, to time the grain shader's cost. */
               val sheetPlain: Boolean = false,
               /** `jb_gpu_hog_mb`: this many MB of graphics memory are taken and held before the first stroke (JbCanvasView.benchHogGpu). */
               val gpuHogMb: Int? = null,
               /** `jb_sheet_cut`: false = a wash too wide for the new view sets whole, as before 2026-11-13 (WetSheet.cutOnMove). */
               val sheetCut: Boolean? = null,
               /** `jb_save_level`: the deflate level of paint store tiles in a save (ArchiveMediaDeflate), to compare. */
               val saveLevel: Int? = null,
               /** `jb_save_paint_mb`: how much paint state a save keeps as paint (JbCanvasView.savePaintBudgetBytes). */
               val savePaintMb: Int? = null,
               /** `jb_stream_saves`: JBX-36 on for this run: streamed saves (S1, S2) and the interrupted move finished (S4). */
               val streamSaves: Boolean = false,
               /** `jb_sheet_wave`: how uneven a quick wash is laid on the wet sheet (WetSheet.wave): 0 even, 0.12 the default, 0.35 the menu's Wavy. */
               val sheetWave: Double? = null,
               /** `jb_layer_blend`: the painted layer's blend mode for the run (BlendMode name, any case), e.g. difference. */
               val layerBlend: String? = null,
               /**
                * `jb_bench_then`: what to do after the last stroke and before the hold, in order, separated by ';':
                * "wait 3000", "undo", "redo", "save" (a snapshot, as the autosave takes one), "savecmp" (two, compared), "savefile" (a real save and open, timed), "savecarry" (the same with a save that rewrites only what changed; repeat it in one run), "reload" (save, open it, save again, compared), "zoom 0.5", "dry" (the wet
                * sheet's water dries where it lies; with `jb_sheet_print_hold_ms` its print waits that long after).
                */
               val then: List<String> = emptyList(),
               /**
                * `jb_bench_board animation`: before the first stroke an animation board is laid over the middle of the page
                * (as the app makes one), so the strokes land partly on its first frame and partly on the shared canvas
                * around it. The step `addframe` in `jb_bench_then` then adds a blank frame, which becomes the one shown.
                */
               val board: String? = null,
               /** `jb_wc_whole_tiles`: the watercolour line finishes whole tiles for every batch of dabs, as before 2026-11-16. */
               val wcWholeTiles: Boolean = false,
               /**
                * `jb_wet_fibres` (a number, 1 = as the paper's catalogue row says) and `jb_wet_pores`: watercolour follows the
                * paper's fibre direction and pore capacity (PaperFibres). `jb_bench_paper`: the surface id to paint on.
                */
               val wetFibres: Double? = null,
               val wetPores: Double? = null,
               /** `jb_wet_bleed`: the bleed's pace, times the paper's own (PaperFibres.bleed). */
               val wetBleed: Double? = null,
               /** `jb_wet_fibres_on` (boolean): the switch itself (PaperFibres.on); any of the numbers above also turns it on. */
               val wetFibresOn: Boolean? = null,
               /** `jb_wet_tune "felt=0.02,sieve=0.9"`: the bleed's tuning numbers by name (PaperFibres.tune). */
               val wetTune: Map<String, Double> = emptyMap(),
               /** `jb_wet_fibre_angle`: every fibre at this angle in degrees (PaperFibres.forceAngleDeg); "none" clears it. */
               val wetFibreAngle: String? = null,
               val paper: String? = null,
               /** `jb_wc_finish_check`: each partial finish is compared with a whole one; the step `wccheck` in `jb_bench_then` reports. */
               val wcFinishCheck: Boolean = false,
               /** `jb_stamp_skip` (default true): stamps skip the empty pixels of their squares; false = as before 2026-12-24 (L6-b). */
               val stampSkip: Boolean = true,
               /** `jb_stamp_check`: each stamp stroke is drawn once more the other way at its lift and the tiles compared. */
               val stampCheck: Boolean = false,
               /** `jb_frame_log`: every frame of each stroke is logged, a line each (FrameStats.frameLines). */
               val frameLog: Boolean = false,
               /** `jb_lift_old`: a line is checked at the pen's lift by laying all its dabs once more, as until 2026-12-25 (L6-c). */
               val liftOld: Boolean = false,
               /** `jb_dry_thin`: a wide pencil's marks waiting for one frame, laid together up to this share of its width (0: every one, as before; MED-e). */
               val dryThin: Double? = null,
               /** `jb_wc_break_reopen` (debug builds only, like every bench extra): `wcReopenProbe` drops the line records from the reopened file on purpose; the probe must then FAIL (break-test rule). */
               val wcBreakReopen: Boolean = false,
               /** Debug-only resolved nominal stamp size; null retains the actual recipe. */
               val sizeOverridePx: Float? = null,
               /** `jb_bench_under`: the brush that draws the test stroke's colour stripes (cases `tstripe*`), e.g. a soft airbrush. */
               val under: String? = null,
               /** `jb_stick`: pencil numbers laid over the job brush's stick for this run (BenchStick). */
               val stick: String? = null) {
        init {
            BenchBrushOverride.requireSize(sizeOverridePx)
            require(sizeOverridePx == null || cases.all { it in setOf("turns", "fastC", "slowC", "scribble", "spiral", "topScribble", "blue1", "blue2", "blue3", "lineParity") }) {
                "The debug size override is supported only by the ordinary MotionEvent replay cases"
            }
        }
    }

    private val ui = Handler(Looper.getMainLooper())
    private val jobs = ArrayDeque<Triple<BrushPreset, String, Int>>()
    private var selectBench: SelectBench? = null
    private var selectBrushModeBench: SelectBrushModeBench? = null
    private var selectPaintBench: SelectPaintBench? = null
    private var fillBench: FillBench? = null
    private var lineMoveBench: LineMoveBench? = null
    private var paintReorderBench: PaintReorderBench? = null
    private var wordsBench: WordsBench? = null
    private var movePlacesBench: MovePlacesBench? = null
    private var handBench: HandBench? = null
    private var exportsBench: ExportsBench? = null
    private var lineCopiesBench: LineCopiesBench? = null
    private var restBench: RestBench? = null
    private var shapeHoldBench: ShapeHoldBench? = null
    private var penButtonBench: PenButtonBench? = null
    private var paintingBench: PaintingBench? = null
    /** Null for ordinary/non-Select work; a request captures the exact Select session's read-only guard. */
    internal val selectCopyGuard: (() -> Boolean)? get() =
        selectBench?.acceptsCopyResult ?: selectBrushModeBench?.acceptsCopyResult

    /** Only Select owns synthetic UI gestures; abort them when its Activity leaves the foreground. */
    fun abortSelect() {
        val selectStopped = selectBench?.abort() == true
        val a10Stopped = selectBrushModeBench?.abort() == true
        val paintStopped = selectPaintBench?.abort() == true
        val fillStopped = fillBench?.abort() == true
        lineMoveBench?.abort(); paintReorderBench?.abort(); wordsBench?.abort(); movePlacesBench?.abort(); handBench?.abort(); exportsBench?.abort(); lineCopiesBench?.abort(); restBench?.abort(); shapeHoldBench?.abort(); penButtonBench?.abort(); paintingBench?.abort()
        if (selectStopped || a10Stopped || paintStopped || fillStopped) onDone()
    }

    /** The screen's lifecycle in the run's log (DRG-e queue 343: the launcher came to front and the run went silent). */
    fun screen(event: String) { Log.i(TAG, "screen: $event") }

    fun start() {
        spec.editableLines?.let { canvas.editableLines = it; Log.i(TAG, "editable lines override: $it") }
        canvas.benchWcWholeTiles(spec.wcWholeTiles)
        cc.joycreator.joybrush.androidkit.gl.media.PaperFibres.let { pf ->
            pf.logPace = true
            spec.wetFibres?.let { pf.strength = it.coerceIn(0.0, 4.0) }
            spec.wetPores?.let { pf.pores = it.coerceIn(0.0, 1.0) }
            spec.wetBleed?.let { pf.bleed = it.coerceIn(0.0, 8.0) }
            spec.wetFibreAngle?.let { pf.forceAngleDeg = it.toDoubleOrNull() }
            for ((name, v) in spec.wetTune) if (name in pf.tune) pf.tune[name] = v else Log.w(TAG, "paper fibres: no tuning number called $name")
            if (spec.wetFibres != null || spec.wetPores != null || spec.wetBleed != null || spec.wetFibreAngle != null || spec.wetTune.isNotEmpty()) pf.on = true
            spec.wetFibresOn?.let { pf.on = it }
            if (pf.on || spec.wetFibresOn != null) Log.i(TAG, "paper fibres: ${if (pf.on) "on" else "off"}, bleed ${pf.bleed}, fibres ${pf.strength}, pores ${pf.pores}, angle ${pf.forceAngleDeg}, ${pf.tune.toSortedMap()}")
        }
        spec.paper?.let { id -> canvas.applyDocumentPaper(cc.joycreator.joybrush.core.doc.Paper(textureId = id)); Log.i(TAG, "paper: $id") }
        canvas.benchWcFinishCheck(spec.wcFinishCheck)
        canvas.benchStamp(spec.stampSkip, spec.stampCheck)
        canvas.benchLiftOld(spec.liftOld)
        if (spec.wcWholeTiles) Log.i(TAG, "watercolour line: whole tiles finished for every batch (the old way)")
        canvas.mediaLegacyWindow = spec.legacy
        spec.slope?.let { canvas.setMediaSlope(it[0], it[1]) }
        // ATL-g C4 check: the painted layer's blend mode for this run (a wet wash on a Difference layer, say).
        spec.layerBlend?.let { name ->
            val mode = cc.joycreator.joybrush.core.doc.BlendMode.values().firstOrNull { it.name.equals(name, true) }
            if (mode != null) { canvas.setLayerBlend(canvas.activeLayerId, mode); Log.i(TAG, "layer blend: $mode") } else Log.w(TAG, "layer blend: no mode $name")
        }
        canvas.mediaWetQuality = spec.wetSubsteps?.let { n ->
            val shipped = cc.joycreator.joybrush.core.media.WetConstants()
            shipped.copy(dt = shipped.dt * shipped.substeps / n, substeps = n)
        }
        spec.atlas?.let { canvas.mediaAtlasEnabled = it; Log.i(TAG, "media atlas: $it") }
        spec.dryThin?.let { cc.joycreator.joybrush.core.media.DryThin.share = it; Log.i(TAG, "pencil marks together: $it of the width") }
        spec.pasteSpacing?.let { cc.joycreator.joybrush.core.media.PasteSpacing.fixed = it; Log.i(TAG, "paste spacing: $it") }
        spec.pasteHeapEvery?.let { cc.joycreator.joybrush.core.media.PasteHeap.every = it; Log.i(TAG, "paste heap every: $it") }
        spec.pasteBands?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.pasteBands = it; Log.i(TAG, "paste bands: $it") }
        spec.copyTwo?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.copyTwo = it; Log.i(TAG, "copy two: $it") }
        spec.bandBatch?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.bandBatch = it; Log.i(TAG, "band batch: $it") }
        spec.bladeWide?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.bladeStepsWide = it; Log.i(TAG, "blade steps wide: $it") }
        spec.hairAtOnce?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.hairStepsAtOnce = it; Log.i(TAG, "hair steps at once: $it") }
        spec.stepsAtOnce?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.stepsAtOnce = it; Log.i(TAG, "steps at once: $it") }
        spec.pairBands?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.pairBands = it; Log.i(TAG, "pair bands: $it") }
        spec.glBinaries?.let { cc.joycreator.joybrush.androidkit.gl.GlProgramBinaries.enabled = it; Log.i(TAG, "gl binaries: $it") }
        spec.pasteEnds?.let { Log.i(TAG, "paste ends: ${it.id}") }
        if (spec.pasteCover != null || spec.pasteCarry != null) Log.i(TAG, "paste cover: ${spec.pasteCover} carry: ${spec.pasteCarry}")
        spec.coarseWater?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.coarseWaterDefault = it; Log.i(TAG, "coarse water: $it") }
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.pasteDetail = spec.pasteDetail
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.pasteWithout = spec.pasteWithout
        cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.stepCostWanted = spec.stepCost
        spec.fastPaint?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.fastPaintDefault = it; Log.i(TAG, "fast paint: $it") }
        spec.quickTilt?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.quickTiltDefault = it; Log.i(TAG, "quick tilt: $it") }
        spec.poolRates?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.poolRatesDefault = it; Log.i(TAG, "pool rates: $it") }
        spec.coarseRun?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.coarseRunDefault = it; Log.i(TAG, "coarse run: $it") }
        spec.atlasRows?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.atlasRowPasses = it; Log.i(TAG, "atlas rows: $it") }
        spec.waterJobs?.let { canvas.mediaWaterJobs = it; Log.i(TAG, "water jobs: $it") }
        spec.wetSheet?.let { cc.joycreator.joybrush.androidkit.gl.media.WetSheet.enabled = it; Log.i(TAG, "wet sheet: $it") }
        cc.joycreator.joybrush.androidkit.gl.media.WetSheet.forcedCell = spec.sheetCell
        spec.sheetCell?.let { Log.i(TAG, "wet sheet cell forced: $it px") }
        spec.zoom?.let { canvas.view.zoom = it; canvas.requestRender(); Log.i(TAG, "view zoom: $it") }
        cc.joycreator.joybrush.androidkit.gl.media.WetSheet.printHoldMs = spec.sheetPrintHoldMs
        cc.joycreator.joybrush.androidkit.gl.media.WetSheet.debugPlain = spec.sheetPlain
        cc.joycreator.joybrush.androidkit.gl.media.WetSheet.cutOnMove = spec.sheetCut ?: true
        spec.saveLevel?.let { cc.joycreator.joybrush.androidkit.io.ArchiveMediaDeflate.level = it.coerceIn(0, 9) }
        if (spec.streamSaves) {
            cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.streamTiles = true
            cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.finishInterruptedMove = true
            cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.sparseLeave = true
            Log.i(TAG, "JBX-36: streamed saves on for this run (S1, S2, S3, S4)")
        }
        spec.savePaintMb?.let { canvas.savePaintBudgetBytes = it.toLong() shl 20 }
        spec.sheetLong?.let { cc.joycreator.joybrush.androidkit.gl.media.WetSheet.longCells = it; Log.i(TAG, "wet sheet: $it cells along the screen") }
        spec.sheetGrain?.let { cc.joycreator.joybrush.androidkit.gl.media.WetSheet.grainPrint = it; Log.i(TAG, "wet sheet grain: $it") }
        applySymmetry()
        spec.sheetWave?.let { cc.joycreator.joybrush.androidkit.gl.media.WetSheet.wave = it; Log.i(TAG, "wet sheet wave: $it") }
        cc.joycreator.joybrush.core.media.WaterJobBudget.forced = spec.waterBudgetK?.let { it * 1000.0 }
        spec.waterBudgetK?.let { Log.i(TAG, "water budget forced: $it k units a frame") }
        spec.mediaBudgetMb?.let { canvas.mediaBudgetHeld = false; canvas.mediaBudgetBytes = it.toLong() shl 20; canvas.mediaBudgetHeld = true; Log.i(TAG, "media room: $it MB") }
        spec.lines?.let { canvas.editableLines = it; Log.i(TAG, "editable lines: $it") }
        spec.dropDry?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasDropDry.on = it; Log.i(TAG, "drop dry water: $it") }
        spec.parkUnits?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasPark.units = it; Log.i(TAG, "water park: $it tiles") }
        if (spec.parkAll) { cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasLeave.parkAll = true; Log.i(TAG, "water park: every leaving tile") }
        spec.water?.let { canvas.mediaWaterAB = cc.joycreator.joybrush.android.WaterTest.of(it).ab; Log.i(TAG, "water test: $it") }
        if ("animationClips" in spec.cases) {
            fun runProof() {
                if(!canvas.surfaceReady || canvas.width==0) { ui.postDelayed({ runProof() },200); return }
                canvas.runAnimationClipsProbe { result ->
                    val report=try { org.json.JSONObject(result) } catch(e:Exception) { org.json.JSONObject().put("passed",false).put("error",result) }
                    logRecordedReport(report.put("case","animationClips"),"fixture","animationClips",0)
                    Log.i(TAG, "done")   // the host runner's end marker (run_native_probe.py)
                    onDone()
                }
            }
            runProof(); return
        }
        if ("tiledLines" in spec.cases) {
            fun look() {
                if (!canvas.surfaceReady || canvas.width == 0) { ui.postDelayed({ look() }, 200); return }
                canvas.runTiledLinesProbe { result ->
                    val report = org.json.JSONObject(result)
                    Log.i(TAG, "tiledLines TOTAL ran=${report.optInt("ran")} failed=${report.optInt("failed")} passed=${report.optBoolean("passed")} ${report.optString("error")}")
                    Log.i(TAG, "done")
                    onDone()
                }
            }
            look(); return
        }
        if ("mergeLook" in spec.cases) {
            fun look() {
                if (!canvas.surfaceReady || canvas.width == 0) { ui.postDelayed({ look() }, 200); return }
                canvas.runMergeLookProbe { result ->
                    // The probe itself logs a line for each check as it goes.
                    val report = org.json.JSONObject(result)
                    // A breath later: hundreds of lines at once and the phone's log drops the ones that follow (Note 9, 12-23).
                    ui.postDelayed({
                        Log.i(TAG, "mergeLook TOTAL ran=${report.optInt("ran")} failed=${report.optInt("failed")} passed=${report.optBoolean("passed")} ${report.optString("error")}")
                        Log.i(TAG, "done")
                        onDone()
                    }, 1500)
                }
            }
            look(); return
        }
        if ("playAll" in spec.cases || "playAllStatic" in spec.cases || "playAllTrace" in spec.cases) {
            PlayAllBench(canvas,clips,static="playAllStatic" in spec.cases,trace="playAllTrace" in spec.cases) {
                if(spec.holdMs>0) { Log.i(TAG,"hold ${spec.holdMs}"); ui.postDelayed({ onDone() },spec.holdMs) }
                else onDone()
            }.start()
            return
        }
        if ("longScrub" in spec.cases) { LongScrubBench(canvas, clips, onDone).start(); return }
        if ("brdOnion" in spec.cases) { BrdOnionBench(canvas, clips, spec.holdMs, onDone).start(); return }
        if ("paintHunt" in spec.cases) { PaintHuntBench(canvas, spec, onDone).start(); return }
        if ("matrix" in spec.cases) { MatrixBench(canvas, spec, onDone).start(); return }
        if ("select" in spec.cases) {
            selectBench = SelectBench(canvas, spec.selectRunId, onDone).also { it.start() }
            return
        }
        if ("paintReorder" in spec.cases) { paintReorderBench = PaintReorderBench(canvas, onDone).also { it.start() }; return }
        if ("words" in spec.cases) {
            val screen = wordsScreen
            if (screen == null) { Log.i(TAG, "words TOTAL failed=no screen"); onDone(); return }
            wordsBench = WordsBench(canvas, screen, onDone).also { it.start() }
            return
        }
        if ("moves" in spec.cases) {
            val screen = wordsScreen
            if (screen == null) { Log.i(TAG, "moves TOTAL failed=no screen"); onDone(); return }
            movePlacesBench = MovePlacesBench(canvas, screen, onDone).also { it.start() }
            return
        }
        if ("shape" in spec.cases || "shapefilm" in spec.cases || "shapesame" in spec.cases) { shapeHoldBench = ShapeHoldBench(canvas, "shapefilm" in spec.cases, "shapesame" in spec.cases, onDone).also { it.start() }; return }
        if ("penbuttons" in spec.cases) {
            val screen = penScreen
            if (screen == null) { Log.i(TAG, "penbuttons TOTAL failed=no screen"); onDone(); return }
            penButtonBench = PenButtonBench(canvas, screen, onDone).also { it.start() }
            return
        }
        // W1-P032's switch, for a script that cannot tap (the Note 9 queue): the same call the menu row makes.
        if ("quickSketchOn" in spec.cases || "quickSketchOff" in spec.cases) {
            val set = cc.joycreator.joybrush.android.quicksketch.QuickSketchSwitch.set(canvas.context, "quickSketchOn" in spec.cases)
            Log.i(TAG, "quickSketch switch set=$set on=${cc.joycreator.joybrush.android.quicksketch.QuickSketchSwitch.isOn(canvas.context)}"); onDone(); return
        }
        if ("painting" in spec.cases) { paintingBench = PaintingBench(canvas, spec.holdMs, onDone).also { it.start() }; return }
        if ("rest" in spec.cases) { restBench = RestBench(canvas, onDone).also { it.start() }; return }
        if ("lineCopies" in spec.cases) {
            val screen = wordsScreen
            if (screen == null) { Log.i(TAG, "copies TOTAL failed=no screen"); onDone(); return }
            lineCopiesBench = LineCopiesBench(canvas, screen, onDone).also { it.start() }
            return
        }
        if ("exports" in spec.cases) {
            val screen = wordsScreen
            if (screen == null) { Log.i(TAG, "exports TOTAL failed=no screen"); onDone(); return }
            exportsBench = ExportsBench(canvas, screen, onDone).also { it.start() }
            return
        }
        if ("hand" in spec.cases || "manyLines" in spec.cases) {
            val screen = wordsScreen
            if (screen == null) { Log.i(TAG, "hand TOTAL failed=no screen"); onDone(); return }
            handBench = HandBench(canvas, screen, "manyLines" in spec.cases, onDone).also { it.start() }
            return
        }
        if ("linesMove" in spec.cases) { lineMoveBench = LineMoveBench(canvas, onDone).also { it.start() }; return }
        if ("fillBench" in spec.cases) {
            // FILL: the paint bucket and the Fill pen on a fresh drawing (synthetic pen events, pixels read back).
            fillBench = FillBench(canvas, spec.selectRunId, onDone).also { it.start() }
            return
        }
        if ("selectPaint" in spec.cases) {
            selectPaintBench = SelectPaintBench(canvas, spec.selectRunId, onDone).also { it.start() }
            return
        }
        if ("selectA10" in spec.cases) {
            selectBrushModeBench = SelectBrushModeBench(canvas, spec.selectRunId, onDone)
            selectBrushModeBench?.start()
            return
        }
        // IMP-a: a brush file from the app's own files folder joins the shelf for this run (`jb_bench_brush_file`), so an
        // imported brush (Val's Krita ink) can be drawn by the bench on a phone, where adb's pen arrives as a finger.
        val extra = fileBrush
        if (extra != null) {
            val prior = canvas.brushPngs
            canvas.brushPngs = { p -> if (p.id == extra.preset.id) extra.images else prior?.invoke(p) }
        }
        val all = BrushLibrary.builtIn() + listOfNotNull(extra?.preset)
        Log.i(TAG, "brushes available: " + all.joinToString(",") { it.id })
        var unibrush = false
        for (b in spec.brushes) {
            val mode = try { BenchUnibrush.resolve(b) } catch (e: IllegalArgumentException) { Log.e(TAG, "${e.message}"); continue }
            val p = mode ?: all.firstOrNull { it.id.equals(b, true) } ?: all.firstOrNull { it.name.equals(b, true) }
            if (p == null) { Log.w(TAG, "no brush '$b'"); continue }
            if (mode != null) unibrush = true
            val effective = BenchStick.apply(BenchBrushOverride.resolve(p, spec.sizeOverridePx), spec.stick)
            // The contact sheet (BrushSetCases): `setA` / `setB` draw in the cell of the brush's place in the list.
            val cell = spec.brushes.indexOf(b)
            // The test stroke's stripes are laid by `jb_bench_under` when given (paint already on the paper), the rest by this brush.
            val under = spec.under?.let { u -> all.firstOrNull { it.id.equals(u, true) } ?: all.firstOrNull { it.name.equals(u, true) } }
            for (c in spec.cases) for (r in 1..spec.runs)
                jobs.addLast(Triple(if (c.startsWith("tstripe") && under != null) under else effective, if (c == "setA" || c == "setB") c + cell else c, r))
        }
        // Texture, Dry and Sparkle draw from PNGs the host controller hands the canvas; it is not running here, so the bench does.
        if (unibrush) canvas.brushPngs = UnibrushResources()::pngs
        waitForSurface()
    }

    /** `jb_symmetry`: a radial symmetry of that many copies about the middle of the view, set on the canvas as the guide widget would. */
    private fun applySymmetry() {
        if (spec.keepsWater && !canvas.mediaKeepsWater) { canvas.mediaKeepsWater = true; Log.i(TAG, "keeps its water: on for this run") }
        spec.groundPick?.let { g -> if (cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.groundPick != g) {
            cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.groundPick = g; Log.i(TAG, "oil picks up the layer underneath: $g") } }
        val n = spec.symmetry ?: return
        if (n == 0) { if (canvas.symmetryGuide != null) Log.i(TAG, "symmetry: none for this run"); canvas.symmetryGuide = null; return }
        val c = canvas.view.screenToDoc(canvas.width / 2f, canvas.height / 2f)
        val guide = cc.joycreator.joybrush.core.guide.Guide.Symmetry(
            cc.joycreator.joybrush.core.shape.Pt(c.first.toDouble(), c.second.toDouble()),
            cc.joycreator.joybrush.core.shape.Pt(c.first.toDouble(), c.second.toDouble() - 400.0), count = n)
        if (canvas.symmetryGuide != guide) Log.i(TAG, "symmetry: $n copies about the middle")
        canvas.symmetryGuide = guide
    }

    /** `jb_bench_then`: one step at a time on the UI thread, each logged, then [onEnd]. */
    private fun runThen(ops: ArrayDeque<String>, onEnd: () -> Unit) {
        val op = ops.removeFirstOrNull()?.trim() ?: run { onEnd(); return }
        val word = op.substringBefore(' '); val arg = op.substringAfter(' ', "").trim()
        Log.i(TAG, "then: $op")
        var delay = 250L
        when (word) {
            "wait" -> delay = arg.toLongOrNull()?.coerceIn(0L, 600_000L) ?: 1000L
            "undo" -> canvas.undo()
            "redo" -> canvas.redo()
            "zoom" -> arg.toFloatOrNull()?.let { canvas.view.zoom = it; canvas.requestRender() }
            "dry" -> canvas.debugDryWetSheet()
            "save" -> canvas.snapshot({ c -> Log.i(TAG, "then: snapshot of ${c.tiles.size} tiles; tile incidents this run: ${cc.joycreator.joybrush.androidkit.diag.TileIncidents.count}") }, { why -> Log.w(TAG, "then: snapshot failed: $why") })
            "unhog" -> canvas.benchUnhogGpu()
            "wccheck" -> canvas.benchWcFinishReport { line -> Log.i(TAG, "then: wccheck: $line") }
            // picturecmp: the picture alone, as an export takes it (JbCanvasView.snapshotPicture), against a whole snapshot:
            // the same picture tiles byte for byte, no paint state, and what it saved in time and memory.
            "picturecmp" -> {
                val t0 = android.os.SystemClock.elapsedRealtime()
                canvas.snapshotPicture({ p ->
                    val t1 = android.os.SystemClock.elapsedRealtime()
                    canvas.snapshot({ a ->
                        val t2 = android.os.SystemClock.elapsedRealtime()
                        val same = p.tiles.size == a.tiles.size && p.tiles.all { (k, v) -> a.tiles[k]?.contentEquals(v) == true }
                        val listed = p.doc.layers.sumOf { l -> l.cels.sumOf { it.floatTiles.size } }
                        val shown = try { cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(p); "an export takes it" } catch (e: Exception) { "AN EXPORT REFUSES IT: ${e.message}" }
                        Log.i(TAG, "then: picturecmp: ${p.tiles.size} picture tiles ${if (same) "byte for byte the whole snapshot's" else "DIFFERENT from the whole snapshot's"}, " +
                            "${p.mediaTiles.size} paint store tiles and $listed listed (the whole one: ${a.mediaTiles.size}, ${a.mediaTiles.values.sumOf { it.size.toLong() } shr 20} MB); " +
                            "read in ${t1 - t0} ms against ${t2 - t1} ms; $shown")
                    }, { why -> Log.w(TAG, "then: picturecmp: whole snapshot failed: $why") })
                }, { why -> Log.w(TAG, "then: picturecmp: FAILED: $why") })
            }
            // addframe: a blank frame on the animation board (`jb_bench_board animation`); it becomes the frame shown, so
            // what was painted on the first frame is no longer on the screen and must still be saved and come back.
            "addframe" -> {
                var n = 0
                canvas.editBoards { d ->
                    val board = d.boards.last { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION }
                    cc.joycreator.joybrush.core.doc.RegionDocumentOps.addFrame(d, board.id, cc.joycreator.joybrush.core.doc.NewFrame.BLANK) { "bench-frame-${System.nanoTime()}-${++n}" }
                }
                canvas.benchState(readPixels = false) { st, err ->
                    val b = st?.doc?.boards?.lastOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.ANIMATION }
                    Log.i(TAG, "then: addframe: ${b?.frames?.size ?: "no"} frames, showing ${b?.frames?.indexOfFirst { it.id == b.currentFrameId }?.plus(1)}${err?.let { "; $it" }.orEmpty()}")
                }
            }
            // The lifecycle gate (jb_bench_life, JBX-37). digest: what the drawing holds now, as two checksums in the log.
            // cover: another screen over this one (pause, stop, save; Back returns). recreate: Android builds the screen
            // again; this runner ends with the old screen and the new one logs its own digest.
            "digest" -> LifeDigest.log(canvas, arg.ifEmpty { "now" })
            "cover" -> life?.invoke("cover") ?: Log.w(TAG, "then: cover needs jb_bench_life")
            // savenow: the working save, asked for as the autosave asks (so the next step can meet it half written).
            "savenow" -> life?.invoke("savenow") ?: Log.w(TAG, "then: savenow needs jb_bench_life")
            "recreate" -> { if (life != null) { life.invoke("recreate"); return } else Log.w(TAG, "then: recreate needs jb_bench_life") }
            // "limits <parts> <nearly>" then "openroom": the drawing room in this process, with the file bounds in reach.
            "limits" -> arg.split(' ').let { cc.joycreator.joybrush.androidkit.io.JbArchive.benchLimits(it[0].toInt(), it[1].toDouble()) }
            "openroom" -> canvas.context.startActivity(android.content.Intent(canvas.context, cc.joycreator.joybrush.android.JoyBrushActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            "savefile" -> benchSaveFile()
            "linecheck" -> { benchLineCheck(arg) { ui.postDelayed({ runThen(ops, onEnd) }, 1_000) }; return }
            "lineopen" -> { benchLineOpen(arg) { ui.postDelayed({ runThen(ops, onEnd) }, 1_000) }; return }
            "savecarry" -> benchSaveCarry()
            // saveleave (ATL-b): the save the screen makes when it is LEFT: the tiles that changed since the last one are read now
            // (never streamed: the graphics stop with the screen), the rest carried from the file. Logs the heap's peak while it runs.
            "saveleave" -> benchSaveLeave()
            "reopen" -> benchReopen()
            // docexport <path to a .joybrush>: the first document board in it is exported as a PNG with and without its page under
            // the paint (DOC-1h), and the two pictures are compared; the page's words must be what differs.
            "docexport" -> benchDocExport(arg)
            // papers [folder] (PAP-c): every paper's grey picture as this phone reads it, then a drawing on one saved, opened and exported.
            "papers" -> { PaperBench(canvas, arg) { ui.postDelayed({ runThen(ops, onEnd) }, 1_000) }.start(); return }
            // bigcanvas (PP-c): a 4096 x 4096 drawing of 8 layers (an ink stroke on each), a watercolour stroke and a fill,
            // each step timed with the heap; follow with `savefile` for the save and reopen of it.
            "bigcanvas" -> { delay = 60_000L; benchBigCanvas() }
            // manylayers <n> [brush]: a phone-page drawing of n layers, a zigzag through every tile of each; follow with `savefile`.
            // Ink makes editable lines (no picture tiles are saved); joybrush.softair paints pixels.
            "manylayers" -> { val words = arg.split(' ').filter { it.isNotEmpty() }; val n = words.getOrNull(0)?.toIntOrNull() ?: 30
                benchManyLayers(n, words.getOrNull(1) ?: "joybrush.ink", words.getOrNull(2) ?: "") { ui.postDelayed({ runThen(ops, onEnd) }, 2_000) }; return }
            "exportcheck" -> { delay = 20_000L; canvas.snapshotPicture({ c -> Thread {
                val said = try { "nothing drawn: ${cc.joycreator.joybrush.androidkit.io.ExportPicture.paintedBounds(cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(c)) == null}" }
                    catch (e: Throwable) { "failed: $e" }
                Log.i(TAG, "then: exportcheck: ${c.tiles.size} tiles, $said; heap ${benchHeapMb()} MB") }.start() }, { why -> Log.i(TAG, "then: exportcheck: failed: $why") }) }
            // brushimport <path to a brush file> (PP-d): the import the app runs, then the brushes written into Supplies and
            // deleted again, with the heap's peak.
            "brushimport" -> benchBrushImport(arg)
            // openwhole 1/0: the check after a leave-save reads the whole file into the heap (the old way) instead of as the app opens it.
            "openwhole" -> benchWholeCheck = arg == "1"
            // reopenline off/on: whether a drawing may grow past what the phone can open (ATL-j's line); off to measure past it.
            "reopenline" -> cc.joycreator.joybrush.core.layers.LayerBudget.reopenLineOn = arg != "off"
            // pan <px>: moves the view sideways by that many screen px, so the tiles that come into view are asked for.
            "pan" -> arg.toFloatOrNull()?.let { canvas.view.panX += it; canvas.requestRender() }
            // savesparse: the save that reads back only the tiles that changed (JbCanvasView.snapshotSparse), then a whole
            // readback of the same drawing: every tile not read must be the tile the whole readback holds, and the file
            // written from the sparse one must open as the whole one. printcheck: the chip's fingerprints against the CPU's.
            "savesparse" -> benchSaveSparse()
            // savestream [undo]: JBX-36 S2 (needs jb_stream_saves). The drawing's checksums first, then the changed-tiles
            // save streamed from the graphics chip; with "undo" the drawing is changed while the save is still reading it.
            // The file must be the drawing as it was when the save began: EXACT. Logs the heap's peak during the save.
            "savestream" -> benchSaveStream(arg)
            "printcheck" -> canvas.benchFingerprintCheck { line -> Log.i(TAG, "then: printcheck: $line") }
            // K26: "k26 <tag>" logs the active layer's editable lines, its slab tiles and a checksum of its pixels; "dellines"
            // deletes every editable line on it as one line edit (Select's Delete), which recomposes the tiles they crossed.
            "k26" -> benchLinesAndPaint(arg.ifEmpty { "now" })
            "dellines" -> {
                val id = canvas.activeLayerId
                val ids = canvas.lineSnapshot.planes.filterKeys { it.layerId == id }
                    .flatMap { (plane, records) -> records.map { cc.joycreator.joybrush.core.stroke.LineAddress(id, plane.celId, it.id) } }.toSet()
                if (ids.isEmpty()) Log.w(TAG, "then: dellines: no lines on $id")
                else canvas.submitLineEdit(cc.joycreator.joybrush.androidkit.lines.LineEdit.Delete(ids)) { r ->
                    Log.i(TAG, "then: dellines: ${ids.size} line(s) ${if (r.ok) "deleted" else "NOT deleted: ${r.message}"}")
                }
            }
            "forgetseen" -> canvas.benchForgetSeenTiles()
            // Between two "savefile" steps of one run: the paint a save keeps (MB), the deflate level of its store tiles.
            "savepaint" -> arg.toLongOrNull()?.let { canvas.savePaintBudgetBytes = it shl 20 }
            // spill <MB>: how many MB of tiles a whole read keeps in memory before spilling the rest to a file (ATL-j); -1 = never (the old way).
            "spill" -> arg.toLongOrNull()?.let { canvas.benchSpillAboveBytes = if (it < 0) -1L else it shl 20 }
            "savelevel" -> arg.toIntOrNull()?.let { cc.joycreator.joybrush.androidkit.io.ArchiveMediaDeflate.level = it.coerceIn(0, 9) }
            // Save, open what was saved, save again: every paint store tile must come back byte for byte (opening uploads
            // them through the same reused buffers; the pictures are counted apart, an open may redraw them).
            "reload" -> canvas.snapshot({ a ->
                try {
                    canvas.load(a) {
                        canvas.snapshot({ b ->
                            val stores = a.mediaTiles.count { (k, v) -> b.mediaTiles[k]?.contentEquals(v) != true } + b.mediaTiles.keys.count { it !in a.mediaTiles }
                            val looks = a.tiles.count { (k, v) -> b.tiles[k]?.contentEquals(v) != true } + b.tiles.keys.count { it !in a.tiles }
                            Log.i(TAG, "then: reload: after open and save again, $stores of ${a.mediaTiles.size} paint store tiles differ, $looks of ${a.tiles.size} picture tiles differ")
                        }, { why -> Log.w(TAG, "then: snapshot failed: $why") })
                    }
                } catch (x: Exception) { Log.w(TAG, "then: reload refused: ${x.message}") }
            }, { why -> Log.w(TAG, "then: snapshot failed: $why") })
            // Two saves of the same drawing, the paint stores read back with the reused buffers and then with new ones for
            // every tile: the bytes must be the same (GlPaintEngine.reuseMediaStaging, 2026-11-13).
            "savecmp" -> {
                val t0 = android.os.SystemClock.elapsedRealtime()
                canvas.snapshot({ a ->
                    val t1 = android.os.SystemClock.elapsedRealtime()
                    canvas.benchReuseMediaStaging(false)
                    canvas.snapshot({ b ->
                        val t2 = android.os.SystemClock.elapsedRealtime()
                        canvas.benchReuseMediaStaging(true)
                        val same = a.mediaTiles.size == b.mediaTiles.size && a.mediaTiles.all { (k, v) -> b.mediaTiles[k]?.contentEquals(v) == true } &&
                            a.tiles.size == b.tiles.size && a.tiles.all { (k, v) -> b.tiles[k]?.contentEquals(v) == true }
                        Log.i(TAG, "then: savecmp: ${a.tiles.size} tiles and ${a.mediaTiles.size} paint store tiles, ${if (same) "byte for byte the same" else "DIFFERENT"} with reused and with new buffers; ${t1 - t0} ms reused, ${t2 - t1} ms new")
                    }, { why -> canvas.benchReuseMediaStaging(true); Log.w(TAG, "then: snapshot failed: $why") })
                }, { why -> Log.w(TAG, "then: snapshot failed: $why") })
            }
            // As the autosave does while the person paints: the wet sheet's wash is in the save and stays wet. The tiles'
            // bytes are summed so two saves can be compared in the log.
            "savewet" -> canvas.snapshot({ c ->
                var sum = 0L; for (b in c.tiles.values) { var s = 0L; for (x in b) s += (x.toInt() and 0xFF); sum += s }
                Log.i(TAG, "then: snapshot (kept wet) of ${c.tiles.size} tiles, sum $sum")
            }, { why -> Log.w(TAG, "then: snapshot failed: $why") }, keepWet = true)
            "" -> delay = 0L
            else -> Log.w(TAG, "then: unknown step '$op'")
        }
        ui.postDelayed({ runThen(ops, onEnd) }, delay)
    }

    /**
     * `savefile`: a real save and a real open of what is on the canvas, timed (the paint-store save, 2026-11-15): the
     * readback on the GL thread, the archive written to a scratch file, read again and compared store tile by store tile,
     * loaded onto the canvas, and read back once more. The numbers a save's size is judged by: milliseconds, bytes on disk,
     * and the Java heap at each point (sampled, so a peak between two points is not seen: read the GC lines beside it).
     * Each stage runs after the one before has let go of its copy (the tiles are compared by checksum), so the heap is
     * what a real save and a real open hold, not both at once.
     */
    /** K26: what the active layer holds now, in one log line: editable lines, slab tiles, painted pixels, a checksum. */
    private fun benchLinesAndPaint(tag: String) {
        val id = canvas.activeLayerId
        val snap = canvas.lineSnapshot
        val lines = snap.planes.filterKeys { it.layerId == id }.values.sumOf { it.size }
        val items = snap.holdsItemsOnLayer(id)
        canvas.benchState(readPixels = true) { st, err ->
            if (st == null) { Log.w(TAG, "then: k26 $tag: no state ($err)"); return@benchState }
            val tiles = st.planes["visible"].orEmpty()
            val crc = java.util.zip.CRC32()
            var painted = 0L; var dark = 0L
            for (key in tiles.keys.sorted()) {
                val b = tiles.getValue(key)
                crc.update(b)
                var i = 0
                while (i + 3 < b.size) {
                    val a = b[i + 3].toInt() and 0xFF
                    if (a > 32) {
                        painted++
                        val lum = (b[i].toInt() and 0xFF) + (b[i + 1].toInt() and 0xFF) + (b[i + 2].toInt() and 0xFF)
                        if (a > 128 && lum < 3 * 96) dark++
                    }
                    i += 4
                }
            }
            Log.i(TAG, "then: k26 $tag: lines $lines, layer holds items $items, slab tiles ${snap.slabTiles}, tiles ${tiles.size}, " +
                "painted px $painted, dark px $dark, crc ${java.lang.Long.toHexString(crc.value)}, undo ${st.undoDepth}")
        }
    }

    /** What a drawing holds, one tile at a time: layers, lines, and a sum over every picture tile, look, slab and line. */
    private fun benchDigest(c: cc.joycreator.joybrush.androidkit.io.JbContents): String {
        val crc = java.util.zip.CRC32()
        fun mix(t: String) = crc.update(t.toByteArray())
        fun tiles(what: String, keys: Collection<Any>, read: (Any) -> ByteArray) {
            for (k in keys.sortedBy { it.toString() }) { mix("$what $k "); crc.update(read(k)) }
        }
        @Suppress("UNCHECKED_CAST") fun <K> all(what: String, m: Map<K, ByteArray>) = tiles(what, m.keys.map { it as Any }) { m.getValue(it as K) }
        all("tile", c.tiles); all("look", c.looks); all("slab", c.slabs)
        for (l in c.doc.layers) mix("layer ${l.id} ${l.name} ${l.opacity} ${l.blend} ")
        val lines = c.strokes.values.flatten()
        for (r in lines.sortedBy { it.id }) mix("line ${r.id} ${r.brushId} ${r.colorArgb} ${r.samples.size} ")
        return "${c.doc.layers.size} layers, ${lines.size} lines, ${c.tiles.size} tiles, ${c.looks.size} looks, sum ${java.lang.Long.toHexString(crc.value)}"
    }

    /** Saves the drawing on screen the way Save a copy does, to the cache as [name], and says what it holds. */
    private fun benchLineCheck(name: String, done: () -> Unit) {
        fun say(m: String) = ui.post { Log.i(TAG, "then: linecheck $name: $m"); done() }
        val file = java.io.File(canvas.context.cacheDir, "$name.joybrush")
        canvas.snapshot({ a ->
            Thread {
                try {
                    val digest = benchDigest(a)   // before the save: a finished save lets go of what it spilled
                    cc.joycreator.joybrush.androidkit.io.JbArchive.save(file, a)
                    say("saved ${file.length() shr 10} KB; $digest; heap ${benchHeapMb()} MB of ${Runtime.getRuntime().maxMemory() shr 20}")
                } catch (x: Throwable) { say("FAILED: $x") }
            }.start()
        }, { why -> say("FAILED: $why") })
    }

    /** Opens [name] from the cache as the app opens a drawing, puts it on the canvas, and says what the canvas then holds. */
    private fun benchLineOpen(name: String, done: () -> Unit) {
        fun say(m: String) = ui.post { Log.i(TAG, "then: lineopen $name: $m"); if (!m.startsWith("file holds")) done() }
        val file = java.io.File(canvas.context.cacheDir, "$name.joybrush")
        Thread {
            try {
                val back = cc.joycreator.joybrush.androidkit.io.JbArchive.openDeferringMedia(file)
                say("file holds ${benchDigest(back)}")
                ui.post {
                    try {
                        canvas.load(back) {
                            ui.postDelayed({
                                canvas.snapshot({ c ->
                                    Thread { try { say("canvas holds ${benchDigest(c)}; heap ${benchHeapMb()} MB") } catch (x: Throwable) { say("FAILED: $x") } }.start()
                                }, { why -> say("FAILED: $why") })
                            }, 1_000)
                        }
                    } catch (x: Throwable) { say("FAILED: $x") }
                }
            } catch (x: Throwable) { say("FAILED: $x") }
        }.start()
    }

    private fun benchSaveFile() {
        val file = java.io.File(canvas.context.cacheDir, "bench-savefile.joybrush")
        val h0 = benchHeapMb()
        val t0 = android.os.SystemClock.elapsedRealtime()
        canvas.snapshot({ a ->
            val t1 = android.os.SystemClock.elapsedRealtime()
            val h1 = benchHeapMb()
            Thread({
                try {
                    cc.joycreator.joybrush.androidkit.io.JbArchive.save(file, a)
                    val t2 = android.os.SystemClock.elapsedRealtime()
                    val h2 = benchHeapMb()
                    val sums = SaveSums(a)
                    val line = "savefile: ${a.tiles.size} picture tiles, ${a.mediaTiles.size} paint store tiles ${sums.byStore} (${sums.rawStores shr 20} MB raw); " +
                        "read back from the screen ${t1 - t0} ms; written ${t2 - t1} ms, ${file.length() shr 10} KB on disk; heap $h0 -> $h1 -> $h2 MB of ${Runtime.getRuntime().maxMemory() shr 20}"
                    // The open starts from the UI thread's next turn, on a thread of its own: this one, and the copy it holds, is gone by then.
                    ui.post { Log.i(TAG, "then: $line"); ui.postDelayed({ benchOpenFile(file, sums) }, 400) }
                } catch (x: Throwable) {
                    ui.post { Log.w(TAG, "then: savefile: the save failed: ${x.javaClass.simpleName}: ${x.message}; heap ${benchHeapMb()} MB") }
                }
            }, "bench-savefile").start()
        }, { why -> Log.w(TAG, "then: savefile: snapshot failed: $why") })
    }

    private fun benchSaveLeave() {
        cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.trace = { Log.i(TAG, "then: saveleave trace: $it") }
        val file = java.io.File(canvas.context.cacheDir, "bench-saveleave.joybrush")
        if (benchLeaveMemo == null) { file.delete(); java.io.File(file.path + ".bak").delete() }
        val first = benchLeaveMemo == null
        val before = benchHeapMb()
        val peak = java.util.concurrent.atomic.AtomicLong(before.toLong())
        val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
        Thread({ while (sampling.get()) { peak.updateAndGet { maxOf(it, benchHeapMb().toLong()) }; try { Thread.sleep(15) } catch (_: InterruptedException) { } } }, "bench-heap-peak").also { it.isDaemon = true }.start()
        val t0 = android.os.SystemClock.elapsedRealtime()
        canvas.snapshotSparse({ s ->
            val t1 = android.os.SystemClock.elapsedRealtime()
            val report = canvas.lastSparseReport
            Thread({
                try {
                    val memo = cc.joycreator.joybrush.androidkit.io.JbArchive.saveCarrying(file, s, benchLeaveMemo)
                    val t2 = android.os.SystemClock.elapsedRealtime()
                    sampling.set(false)
                    // The save itself is done here: say so before the check that opens the whole file again (ATL-j: at bench zoom 0.12 the WRITE
                    // holds 150-176 MB of 512 all the way, and it is this open that runs out of memory).
                    ui.post { Log.i(TAG, "then: saveleave: WRITTEN ${file.length() shr 10} KB, ${memo.carried} carried, ${memo.fresh} compressed in ${t2 - t1} ms; heap peak while writing ${peak.get()} MB; now opening the whole file again to check it") }
                    // Opened the way the app opens a drawing: tiles stay in the file (ATL-k). `openwhole` is the old whole read.
                    val back = try { if (benchWholeCheck) cc.joycreator.joybrush.androidkit.io.JbArchive.open(file) else cc.joycreator.joybrush.androidkit.io.JbArchive.openDeferringMedia(file) } catch (x: OutOfMemoryError) {
                        ui.post { Log.w(TAG, "then: saveleave: OPEN FAILED, out of memory opening the file just written (${file.length() shr 10} KB): the saved file is whole, but this phone's heap cannot hold the drawing to open it") }
                        return@Thread
                    }
                    ui.post {
                        benchLeaveMemo = memo
                        Log.i(TAG, "then: saveleave: ${if (first) "first (everything read)" else "after the last one"}; whole=${s.whole}; read ${t1 - t0} ms ($report); written ${t2 - t1} ms, " +
                            "${memo.carried} entries carried, ${memo.fresh} compressed, ${file.length() shr 10} KB; heap $before MB -> peak ${peak.get()} MB of ${Runtime.getRuntime().maxMemory() shr 20}; " +
                            "opened again: ${back.tiles.size} picture tiles, ${back.mediaTiles.size} paint store tiles (the paint a leave keeps is at most ${canvas.savePaintBudgetBytes shr 20} MB)")
                    }
                } catch (x: Throwable) {
                    sampling.set(false)
                    ui.post { Log.w(TAG, "then: saveleave: the save failed: ${x.javaClass.simpleName}: ${x.message}; heap peak ${peak.get()} MB") }
                }
            }, "bench-saveleave").start()
        }, { why -> sampling.set(false); Log.w(TAG, "then: saveleave: snapshot failed: $why") }, false, benchLeaveMemo == null, false)
    }
    private var benchLeaveMemo: cc.joycreator.joybrush.androidkit.io.JbArchive.SaveMemo? = null
    private var benchWholeCheck = false

    /** [home]'s folder opened again with every folder call counted and timed into [spent] (name -> [calls, ns]). */
    private fun timedFolder(home: com.fadcam.joyfolder.JoyFolder, spent: java.util.concurrent.ConcurrentHashMap<String, LongArray>): com.fadcam.joyfolder.JoyFolder {
        val real = home.fs
        val clocked = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.fadcam.joyfolder.JoyFs::class.java)) { _, m, args ->
            val t = System.nanoTime()
            try { m.invoke(real, *(args ?: emptyArray())) }
            catch (e: java.lang.reflect.InvocationTargetException) { throw e.cause ?: e }
            finally { spent.getOrPut(m.name) { LongArray(2) }.let { it[0]++; it[1] += System.nanoTime() - t } }
        } as com.fadcam.joyfolder.JoyFs
        return com.fadcam.joyfolder.JoyFolder.open(clocked)
    }

    private fun benchBrushImport(path: String) {
        System.gc()
        val h0 = benchHeapMb()
        val peak = java.util.concurrent.atomic.AtomicLong(h0.toLong())
        val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
        Thread({ while (sampling.get()) { peak.updateAndGet { maxOf(it, benchHeapMb().toLong()) }; try { Thread.sleep(15) } catch (_: InterruptedException) { } } }, "bench-heap-peak").also { it.isDaemon = true }.start()
        Thread({
            val msg = try {
                val file = java.io.File(path)
                val t0 = android.os.SystemClock.elapsedRealtime()
                val read = file.inputStream().use { cc.joycreator.joybrush.androidkit.BrushFileImport.readCapped(it, file.length()) }
                val bytes = read.bytes ?: throw IllegalStateException(read.sentence ?: "not read")
                Log.i(TAG, "then: brushimport stage: read ${bytes.size} bytes in ${android.os.SystemClock.elapsedRealtime() - t0} ms; heap ${benchHeapMb()} MB")
                val outcome = cc.joycreator.joybrush.androidkit.BrushFileImport.run(file.name, bytes)
                val t1 = android.os.SystemClock.elapsedRealtime()
                Log.i(TAG, "then: brushimport stage: ${outcome.brushes.size} brushes converted in ${t1 - t0} ms; heap ${benchHeapMb()} MB, peak ${peak.get()}")
                // BR-slow: the same folder behind a clock, so the log says which folder calls take the time.
                val spent = java.util.concurrent.ConcurrentHashMap<String, LongArray>()
                val jf = com.fadcam.joyfolder.android.JoyFolderHome.open(canvas.context)?.let { home -> timedFolder(home, spent) }
                var wrote = 0; var removed = 0
                if (jf != null) {
                    val added = cc.joycreator.joybrush.android.library.SuppliesBrushes.addCounted(jf, outcome.brushes)
                    wrote = added.written.size
                    for (rel in added.written) if (jf.fs.delete(rel)) removed++   // nothing of this run stays in the folder
                }
                val t2 = android.os.SystemClock.elapsedRealtime()
                Log.i(TAG, "then: brushimport folder calls: " + spent.entries.sortedByDescending { it.value[1] }.joinToString { "${it.key} ${it.value[0]}x ${it.value[1] / 1_000_000} ms" })
                "brushimport: ${file.length() shr 20} MB, ${outcome.brushes.size} brushes read in ${t1 - t0} ms; " +
                    (if (jf == null) "no Joy folder, nothing written" else "$wrote written and $removed removed in ${t2 - t1} ms") +
                    "; heap $h0 -> peak ${peak.get()} MB of ${Runtime.getRuntime().maxMemory() shr 20}" + (if (outcome.brushes.isEmpty()) "; ${outcome.sentence}" else "")
            } catch (x: Throwable) { "brushimport: failed ${x.javaClass.simpleName}: ${x.message}; heap peak ${peak.get()} MB" }
            sampling.set(false)
            ui.post { Log.i(TAG, "then: $msg") }
        }, "bench-brushimport").start()
    }

    private fun benchBigCanvas() {
        val all = BrushLibrary.builtIn()
        fun brush(name: String) = all.firstOrNull { it.id.equals(name, true) } ?: all.firstOrNull { it.name.equals(name, true) }
        val ink = brush("joybrush.ink"); val wet = brush("media:wet:Round")
        if (ink == null || wet == null) { Log.w(TAG, "then: bigcanvas: a brush is missing"); return }
        val side = 4096
        val t0 = android.os.SystemClock.elapsedRealtime()
        canvas.benchFreshDrawing(side, side) {
            canvas.view.zoom = 0.25f
            canvas.colorArgb = 0xFF2050C0.toInt()
            fun say(m: String) = Log.i(TAG, "then: bigcanvas: $m; ${android.os.SystemClock.elapsedRealtime() - t0} ms; heap ${benchHeapMb()} MB of ${Runtime.getRuntime().maxMemory() shr 20}")
            fun line(y: Float) = (0..40).map { i -> (side * (0.05f + 0.9f * i / 40)) to (y + side * 0.06f * i / 40) }
            say("fresh ${side}x$side")
            var layer = 0
            fun next() {
                if (layer == 8) {
                    canvas.preset = wet
                    say("a watercolour stroke started ${canvas.drawStrokeAsPen(line(side * 0.5f), 0.9f)}")
                    ui.postDelayed({
                        // a closed ring below the other strokes, then a fill tapped inside it
                        canvas.preset = ink
                        val r = side * 0.04f
                        val ring = (0..72).map { i -> val a = i * Math.PI / 36; (side * 0.5f + r * Math.cos(a).toFloat()) to (side * 0.93f + r * Math.sin(a).toFloat()) }
                        say("a ring started ${canvas.drawStrokeAsPen(ring, 0.9f)}")
                        ui.postDelayed({
                            canvas.tapFill(side * 0.5f, side * 0.93f)
                            ui.postDelayed({ say("fill step over (a refusal is logged above if it did not fill)") }, 8_000)
                        }, 3_000)
                    }, 10_000)
                    return
                }
                if (layer > 0) say("layer added ${canvas.addLayer()}")
                canvas.preset = ink
                ui.postDelayed({
                    say("ink stroke on layer ${layer + 1} started ${canvas.drawStrokeAsPen(line(side * (0.08f + 0.1f * layer)), 0.9f)}")
                    layer++
                    ui.postDelayed({ next() }, 1_500)
                }, 500)
            }
            next()
        }
    }

    /** [lines]: "" none; "oneline" one ink line on the top layer; "lines" one on every layer (editable lines on paint). */
    private fun benchManyLayers(n: Int, brush: String, lines: String, done: () -> Unit) {
        val all = BrushLibrary.builtIn()
        val ink = all.firstOrNull { it.id.equals(brush, true) }
        if (ink == null) { Log.w(TAG, "then: manylayers: no brush $brush"); done(); return }
        val w = 1080
        val h = 2220
        val t0 = android.os.SystemClock.elapsedRealtime()
        canvas.benchFreshDrawing(w, h) {
            canvas.view.zoom = 0.9f
            fun say(m: String) = Log.i(TAG, "then: manylayers: $m; ${android.os.SystemClock.elapsedRealtime() - t0} ms; heap ${benchHeapMb()} MB of ${Runtime.getRuntime().maxMemory() shr 20}")
            // A zigzag whose rows are 200 px apart passes through every 256 px tile of the page.
            val path = (0 until 12).flatMap { row ->
                (0..20).map { i -> val x = w * (0.02f + 0.96f * i / 20); (if (row % 2 == 0) x else w - x) to (60f + 190f * row) }
            }
            var layer = 0
            var added = 1
            fun next() {
                if (layer == n) { say("done: $added layers"); done(); return }
                if (layer > 0) { if (canvas.addLayer()) added++ else { say("layer ${layer + 1} refused; done: $added layers"); done(); return } }
                canvas.preset = ink
                canvas.colorArgb = 0xFF000000.toInt() or (0x2050C0 + layer * 0x070503)
                ui.postDelayed({
                    if (!canvas.drawStrokeAsPen(path, 0.9f)) say("stroke on layer ${layer + 1} did not start")
                    layer++
                    if (layer % 5 == 0) say("painted layer $layer")
                    val line = lines == "lines" || (lines == "oneline" && layer == n)
                    if (!line) ui.postDelayed({ next() }, 1_800) else ui.postDelayed({
                        canvas.preset = all.first { it.id.equals("joybrush.ink", true) }
                        canvas.colorArgb = 0xFF101010.toInt()
                        if (!canvas.drawStrokeAsPen(path.map { (x, y) -> y * w / h to x * h / w }, 0.9f)) say("line on layer $layer did not start")
                        ui.postDelayed({ next() }, 1_800)
                    }, 1_800)
                }, 400)
            }
            next()
        }
    }

    private fun benchDocExport(path: String) {
        fun say(m: String) { ui.post { Log.i(TAG, "then: docexport: $m") } }
        Thread({
            try {
                val contents = cc.joycreator.joybrush.androidkit.io.JbArchive.openDeferringMedia(java.io.File(path))
                val board = contents.doc.boards.lastOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.DOCUMENT }
                    ?: throw IllegalStateException("no document board (${contents.doc.boards.map { it.kind }})")
                fun shot(of: cc.joycreator.joybrush.androidkit.io.JbContents, withPage: Boolean): IntArray {
                    val req = cc.joycreator.joybrush.androidkit.io.BoardExportRequest(of.doc.id, board.id, board.kind,
                        cc.joycreator.joybrush.core.chrome.BoardExportLayout.Scope.BOARD, cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format.PNG,
                        null, null, null, emptyList(), emptyList(), false)
                    // "without the page" is a white page: an export of a document board refuses to go without one.
                    val page = if (withPage) requireNotNull(cc.joycreator.joybrush.android.board.DocBoardPageExport.underlay(board)) { "the page could not be drawn" }
                        else { block: cc.joycreator.joybrush.core.doc.RectPx -> ByteArray(block.w * block.h * 4) { -1 } }
                    cc.joycreator.joybrush.androidkit.io.BoardExport.stage(of, req, canvas.context.cacheDir, tweenRenderer = null, pageUnderlay = page).use { st ->
                        val bmp = android.graphics.BitmapFactory.decodeFile(st.files.single().file.path)
                        check(bmp.width == board.rect.w && bmp.height == board.rect.h) { "picture ${bmp.width}x${bmp.height}, board ${board.rect.w}x${board.rect.h}" }
                        return IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
                    }
                }
                val before = shot(contents, true)
                val plain = shot(contents, false)
                val words = before.indices.count { before[it] != plain[it] }
                ui.post {
                    try {
                        canvas.load(contents, { why -> Log.i(TAG, "then: docexport: failed to load: $why") }) {
                            // A pen stroke corner to corner of the middle of the board, as the pen makes it.
                            val r = board.rect
                            val line = (0..40).map { i -> (r.x + r.w * (0.2f + 0.6f * i / 40)) to (r.y + r.h * (0.3f + 0.2f * i / 40)) }
                            val drew = canvas.drawStrokeAsPen(line, 0.9f)
                            ui.postDelayed({ canvas.snapshot({ after ->
                                Thread({
                                    try {
                                        val now = shot(after, true)
                                        val ink = now.indices.count { now[it] != before[it] }
                                        say("board ${r.w}x${r.h}: the page's words and ground are in the picture ($words px differ from a white page); " +
                                            "a pen stroke (started $drew) is on top of the page: $ink px differ from the picture before it")
                                    } catch (x: Throwable) { say("failed after the stroke ${x.javaClass.simpleName}: ${x.message}") }
                                }, "bench-docexport2").start()
                            }, { why -> say("failed snapshot: $why") }) }, 3000)
                        }
                    } catch (x: Throwable) { Log.i(TAG, "then: docexport: failed ${x.javaClass.simpleName}: ${x.message}") }
                }
            } catch (x: Throwable) { say("failed ${x.javaClass.simpleName}: ${x.message}") }
        }, "bench-docexport").start()
    }

    /** `reopen` (ATL-k): the file `saveleave` wrote is opened as the app opens a drawing (tiles left in the file) and put on the canvas. */
    private fun benchReopen() {
        val file = java.io.File(canvas.context.cacheDir, "bench-saveleave.joybrush")
        System.gc()
        val h0 = benchHeapMb()
        val peak = java.util.concurrent.atomic.AtomicLong(h0.toLong())
        val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
        Thread({ while (sampling.get()) { peak.updateAndGet { maxOf(it, benchHeapMb().toLong()) }; try { Thread.sleep(15) } catch (_: InterruptedException) { } } }, "bench-heap-peak").also { it.isDaemon = true }.start()
        val t0 = android.os.SystemClock.elapsedRealtime()
        Thread({
            try {
                val back = cc.joycreator.joybrush.androidkit.io.JbArchive.openDeferringMedia(file)
                val t1 = android.os.SystemClock.elapsedRealtime()
                ui.post {
                    try {
                        canvas.load(back, { why -> sampling.set(false); Log.w(TAG, "then: reopen: a tile could not be read again: $why") }) {
                            sampling.set(false)
                            benchLeaveMemo = null
                            Log.i(TAG, "then: reopen: opened again, ${back.tiles.size} picture tiles, ${back.mediaTiles.size} paint store tiles; index in ${t1 - t0} ms, on the canvas in ${android.os.SystemClock.elapsedRealtime() - t1} ms; heap $h0 MB -> peak ${peak.get()} MB of ${Runtime.getRuntime().maxMemory() shr 20}")
                        }
                    } catch (x: Throwable) { sampling.set(false); Log.w(TAG, "then: reopen: refused: ${x.javaClass.simpleName}: ${x.message}") }
                }
            } catch (x: Throwable) {
                sampling.set(false)
                ui.post { Log.w(TAG, "then: reopen: reading the file failed: ${x.javaClass.simpleName}: ${x.message}; heap ${benchHeapMb()} MB of ${Runtime.getRuntime().maxMemory() shr 20}") }
            }
        }, "bench-reopen").start()
    }

    /** The memo of this run's last `savecarry` step: the next one carries from the file it wrote. */
    private var benchCarryMemo: cc.joycreator.joybrush.androidkit.io.JbArchive.SaveMemo? = null

    /**
     * `savecarry`: a save that rewrites only what changed (JbArchive.saveCarrying), timed, then the file opened and every
     * tile compared with what was on the canvas. The first one of a run writes everything; one after an `undo` or with
     * nothing changed carries the rest from the file the step before wrote.
     */
    private fun benchSaveCarry() {
        val file = java.io.File(canvas.context.cacheDir, "bench-savecarry.joybrush")
        if (benchCarryMemo == null) { file.delete(); java.io.File(file.path + ".bak").delete() }
        val t0 = android.os.SystemClock.elapsedRealtime()
        canvas.snapshot({ a ->
            val t1 = android.os.SystemClock.elapsedRealtime()
            val memoBefore = benchCarryMemo
            Thread({
                try {
                    val memo = cc.joycreator.joybrush.androidkit.io.JbArchive.saveCarrying(file, a, memoBefore)
                    val t2 = android.os.SystemClock.elapsedRealtime()
                    val sums = SaveSums(a)
                    val line = "savecarry: ${a.tiles.size} picture tiles, ${a.mediaTiles.size} paint store tiles (${sums.rawStores shr 20} MB raw); read back from the screen ${t1 - t0} ms; " +
                        "written ${t2 - t1} ms, ${memo.carried} entries carried and ${memo.fresh} compressed, ${file.length() shr 10} KB on disk; heap ${benchHeapMb()} MB"
                    ui.post {
                        benchCarryMemo = memo
                        Log.i(TAG, "then: $line")
                        ui.postDelayed({
                            Thread({
                                try {
                                    val t3 = android.os.SystemClock.elapsedRealtime()
                                    val back = SaveSums(cc.joycreator.joybrush.androidkit.io.JbArchive.open(file))
                                    val t4 = android.os.SystemClock.elapsedRealtime()
                                    ui.post { Log.i(TAG, "then: savecarry: read again in ${t4 - t3} ms; ${sums.storesDiffering(back)} of ${sums.stores.size} paint store tiles differ, " +
                                        "${sums.looksDiffering(back)} of ${sums.looks.size} picture tiles differ") }
                                } catch (x: Throwable) { ui.post { Log.w(TAG, "then: savecarry: reading the file failed: ${x.javaClass.simpleName}: ${x.message}") } }
                            }, "bench-opencarry").start()
                        }, 300)
                    }
                } catch (x: Throwable) {
                    ui.post { Log.w(TAG, "then: savecarry: the save failed: ${x.javaClass.simpleName}: ${x.message}; heap ${benchHeapMb()} MB") }
                }
            }, "bench-savecarry").start()
        }, { why -> Log.w(TAG, "then: savecarry: snapshot failed: $why") })
    }

    private fun benchSaveSparse() {
        val file = java.io.File(canvas.context.cacheDir, "bench-savecarry.joybrush")
        val t0 = android.os.SystemClock.elapsedRealtime()
        canvas.snapshotSparse({ s ->
            val t1 = android.os.SystemClock.elapsedRealtime()
            val report = canvas.lastSparseReport
            // Every tile was read (nothing remembered yet): there is nothing to hold it against, and two whole drawings
            // and the file read again do not fit this phone's heap. It is written, and the file is checked against it.
            if (s.whole) benchFinishSparse(file, s, null, "the pen waited ${t1 - t0} ms ($report)")
            else canvas.snapshot({ a ->
                val t2 = android.os.SystemClock.elapsedRealtime()
                benchFinishSparse(file, s, a, "the pen waited ${t1 - t0} ms, a whole readback ${t2 - t1} ms ($report)")
            }, { why -> Log.w(TAG, "then: savesparse: whole snapshot failed: $why") })
        }, { why -> Log.w(TAG, "then: savesparse: snapshot failed: $why") })
    }

    /** [a]: the whole drawing read right after [s], or null when [s] is whole itself. */
    private fun benchFinishSparse(file: java.io.File, s: cc.joycreator.joybrush.androidkit.io.SparseContents,
                                  a: cc.joycreator.joybrush.androidkit.io.JbContents?, times: String) {
        val memoBefore = benchCarryMemo
        Thread({
            try {
                val truth = a ?: s.contents
                var verdict = "every tile read (nothing was remembered)"
                if (a != null) {
                    // What the sparse one says against what the drawing holds: a tile that was not read must be, in the
                    // whole readback, a tile with the fingerprint it was left unread for.
                    val fp = cc.joycreator.joybrush.core.paint.TileFingerprint
                    val listed = s.contents.tiles.keys + s.tiles.keys == a.tiles.keys && s.contents.mediaTiles.keys + s.mediaTiles.keys == a.mediaTiles.keys &&
                        s.contents.tiles.keys.none { it in s.tiles } && s.contents.mediaTiles.keys.none { it in s.mediaTiles }
                    val docSame = s.contents.doc == a.doc
                    val readWrong = s.contents.tiles.count { (k, v) -> a.tiles[k]?.contentEquals(v) != true } + s.contents.mediaTiles.count { (k, v) -> a.mediaTiles[k]?.contentEquals(v) != true }
                    val unreadWrong = s.tiles.count { (k, u) -> a.tiles[k]?.let { it.size == u.size && fp.ofBytes(it) == u.print } != true } +
                        s.mediaTiles.count { (k, u) -> a.mediaTiles[k]?.let { it.size == u.size &&
                            (if (k.store == cc.joycreator.joybrush.core.media.MediaStores.GROUND) fp.ofBytes(it) else fp.ofHalves(it)) == u.print } != true }
                    verdict = if (listed && docSame && readWrong == 0 && unreadWrong == 0) "EXACT" else "WRONG (same tiles listed $listed, same document $docSame, $readWrong read tiles differ, $unreadWrong unread tiles differ)"
                }
                val unread = s.tiles.size + s.mediaTiles.size
                val t3 = android.os.SystemClock.elapsedRealtime()
                var needed = ""
                val memo = try { cc.joycreator.joybrush.androidkit.io.JbArchive.saveCarrying(file, s, memoBefore) }
                    catch (x: cc.joycreator.joybrush.androidkit.io.JbArchiveNeedsBytes) {
                        needed = "; THE FILE COULD NOT STAND IN (${x.message}), written from the whole drawing"
                        cc.joycreator.joybrush.androidkit.io.JbArchive.saveCarrying(file, truth, memoBefore)
                    }
                val t4 = android.os.SystemClock.elapsedRealtime()
                val want = SaveSums(truth)
                val line = "savesparse: $verdict; ${truth.tiles.size} picture tiles and ${truth.mediaTiles.size} paint store tiles, $unread not read back; $times; " +
                    "written ${t4 - t3} ms, ${memo.carried} carried and ${memo.fresh} compressed$needed"
                ui.post {
                    benchCarryMemo = memo
                    // The file is read again by a thread that holds only the checksums, after this one has let the drawing go.
                    ui.postDelayed({
                        Thread({
                            val back = try { SaveSums(cc.joycreator.joybrush.androidkit.io.JbArchive.open(file)) } catch (x: Throwable) { null }
                            ui.post {
                                if (back == null) Log.w(TAG, "then: $line; THE FILE COULD NOT BE READ AGAIN")
                                else Log.i(TAG, "then: $line; the file read again: ${want.storesDiffering(back)} of ${want.stores.size} paint store tiles differ, ${want.looksDiffering(back)} of ${want.looks.size} picture tiles differ")
                            }
                        }, "bench-opensparse").start()
                    }, 500)
                }
            } catch (x: Throwable) {
                ui.post { Log.w(TAG, "then: savesparse: FAILED: ${x.javaClass.simpleName}: ${x.message}") }
            }
        }, "bench-savesparse").start()
    }

    private fun benchHeapMb(): Long = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }

    private var benchStreamMemo: cc.joycreator.joybrush.androidkit.io.JbArchive.SaveMemo? = null

    private fun benchSaveStream(change: String) {
        val file = java.io.File(canvas.context.cacheDir, "bench-savestream.joybrush")
        val words = change.split(' ').filter { it.isNotEmpty() }
        // "keep": the file from an earlier run stays (a save killed while writing must leave it whole: JBX-36 S4 on the phone).
        if (benchStreamMemo == null && "keep" !in words) { file.delete(); java.io.File(file.path + ".bak").delete() }
        if ("keep" in words) Log.i(TAG, "then: savestream keep: before this save ${file.name} is ${file.length()} bytes, .tmp ${java.io.File(file.path + ".tmp").exists()}, .bak ${java.io.File(file.path + ".bak").length()} bytes")
        // The truth, read the old way and kept as checksums only; the streamed snapshot is asked for right behind it on the
        // graphics thread, so nothing can change between the two.
        // "heap": no truth is read (it would sit in the heap beside the measurement); the file is not checked.
        if ("heap" in words) { benchStreamAfterTruth(file, words, change, null); return }
        canvas.snapshot({ a -> benchStreamAfterTruth(file, words, change, SaveSums(a)) },
            { why -> Log.w(TAG, "then: savestream: truth snapshot failed: $why") })
    }

    private fun benchStreamAfterTruth(file: java.io.File, words: List<String>, change: String, want: SaveSums?) {
        run {
            System.gc()
            val asked = benchHeapMb()
            val t0 = android.os.SystemClock.elapsedRealtime()
            canvas.snapshotSparse({ s ->
                val t1 = android.os.SystemClock.elapsedRealtime()
                System.gc()
                val got = benchHeapMb()
                val report = canvas.lastSparseReport
                if (!s.streamed) Log.w(TAG, "then: savestream: NOT STREAMED (switch off, no fingerprints, or nothing changed): $report")
                if ("undo" in words) canvas.undo()
                if ("keep" in words) Log.i(TAG, "then: savestream keep: writing now")
                // "die <ms>": the app kills itself that long into the write (SIGKILL: nothing runs on the way out), as Android
                // or a flat battery would. The next start finds the files as they lay (JBX-36 S4 on the phone).
                words.indexOf("die").takeIf { it >= 0 }?.let { at -> words.getOrNull(at + 1)?.toLongOrNull() }?.let { ms ->
                    Thread({ Thread.sleep(ms); Log.i(TAG, "then: savestream: killing the app ${ms} ms into the write"); android.os.Process.killProcess(android.os.Process.myPid()) }, "bench-die").start()
                }
                val memoBefore = benchStreamMemo
                Thread({
                    System.gc()
                    val h0 = benchHeapMb()
                    var peak = h0
                    val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
                    val sampler = Thread({ while (sampling.get()) { peak = maxOf(peak, benchHeapMb()); Thread.sleep(20) } }, "bench-heap").apply { start() }
                    val t2 = android.os.SystemClock.elapsedRealtime()
                    val outcome = try {
                        val memo = cc.joycreator.joybrush.androidkit.io.JbArchive.saveCarrying(file, s, memoBefore)
                        benchStreamMemo = memo
                        "written ${android.os.SystemClock.elapsedRealtime() - t2} ms, ${memo.carried} carried and ${memo.fresh} compressed, ${file.length() shr 10} KB"
                    } catch (x: Throwable) { "SAVE REFUSED: ${x.javaClass.simpleName}: ${x.message}" }
                    sampling.set(false); sampler.join()
                    val back = if (want == null) null else try { SaveSums(cc.joycreator.joybrush.androidkit.io.JbArchive.open(file)) } catch (x: Throwable) { null }
                    val verdict = when {
                        want == null -> "not checked (heap run)"
                        back == null -> "THE FILE COULD NOT BE READ"
                        want.storesDiffering(back) == 0 && want.looksDiffering(back) == 0 -> "EXACT"
                        else -> "WRONG: ${want.looksDiffering(back)} of ${want.looks.size} picture tiles and ${want.storesDiffering(back)} of ${want.stores.size} paint store tiles differ"
                    }
                    ui.post {
                        Log.i(TAG, "then: savestream${if (change.isNotEmpty()) " $change" else ""}: $verdict; streamed ${s.streamed}; the pen waited ${t1 - t0} ms ($report); " +
                            "$outcome; heap ${asked} MB before the read, ${got} MB with the snapshot in hand (it holds ${got - asked} MB), peak ${peak} MB during the save")
                    }
                }, "bench-savestream").start()
            }, { why -> Log.w(TAG, "then: savestream: snapshot failed: $why") })
        }
    }

    /** What a snapshot held, small enough to keep: a checksum a tile, the counts and the stores' raw size. */
    private class SaveSums(c: cc.joycreator.joybrush.androidkit.io.JbContents) {
        val stores: Map<cc.joycreator.joybrush.androidkit.io.MediaTileKey, Long> = c.mediaTiles.mapValues { sum(it.value) }
        val looks: Map<Triple<String, String, String>, Long> = c.tiles.mapValues { sum(it.value) }
        val byStore: Map<String, Int> = c.mediaTiles.keys.groupingBy { it.store }.eachCount().toSortedMap()
        val rawStores: Long = c.mediaTiles.values.sumOf { it.size.toLong() }
        fun storesDiffering(o: SaveSums) = stores.count { (k, v) -> o.stores[k] != v } + o.stores.keys.count { it !in stores }
        fun looksDiffering(o: SaveSums) = looks.count { (k, v) -> o.looks[k] != v } + o.looks.keys.count { it !in looks }
        private companion object { fun sum(b: ByteArray): Long = java.util.zip.CRC32().also { it.update(b) }.value }
    }

    private fun benchOpenFile(file: java.io.File, saved: SaveSums) {
        System.gc()
        val h0 = benchHeapMb()
        val t0 = android.os.SystemClock.elapsedRealtime()
        Thread({
            try {
                val back = if (benchWholeCheck) cc.joycreator.joybrush.androidkit.io.JbArchive.open(file) else cc.joycreator.joybrush.androidkit.io.JbArchive.openDeferringMedia(file)
                val t1 = android.os.SystemClock.elapsedRealtime()
                val h1 = benchHeapMb()
                val differ = saved.storesDiffering(SaveSums(back))
                ui.post {
                    Log.i(TAG, "then: savefile: read again in ${t1 - t0} ms, $differ store tiles differ; heap $h0 -> $h1 MB, native ${android.os.Debug.getNativeHeapAllocatedSize() shr 20} MB")
                    val t2 = android.os.SystemClock.elapsedRealtime()
                    try {
                        canvas.load(back) {
                            val t3 = android.os.SystemClock.elapsedRealtime()
                            ui.postDelayed({
                                System.gc()
                                canvas.snapshot({ c ->
                                    val again = SaveSums(c)
                                    Log.i(TAG, "then: savefile: opened on the canvas in ${t3 - t2} ms; saved again, ${saved.storesDiffering(again)} of ${saved.stores.size} paint store tiles differ, " +
                                        "${saved.looksDiffering(again)} of ${saved.looks.size} picture tiles differ; heap ${benchHeapMb()} MB")
                                    file.delete(); java.io.File(file.path + ".bak").delete()
                                }, { why -> Log.w(TAG, "then: savefile: the second snapshot failed: $why") })
                            }, 400)
                        }
                    } catch (x: Exception) { Log.w(TAG, "then: savefile: the open was refused: ${x.message}") }
                }
            } catch (x: Throwable) {
                ui.post { Log.w(TAG, "then: savefile: reading the file failed: ${x.javaClass.simpleName}: ${x.message}; heap ${benchHeapMb()} MB of ${Runtime.getRuntime().maxMemory() shr 20}") }
            }
        }, "bench-openfile").start()
    }

    private fun waitForSurface() {
        BenchSurfaceWait({ canvas.surfaceReady && canvas.width != 0 }, { d, step -> ui.postDelayed({ step() }, d) },
            { android.os.SystemClock.uptimeMillis() }, { Log.i(TAG, it) }).await(::startAfterSurface) { why ->
            // Every job still to run gets its row (pass false, with the reason), then `done`: a bench never ends silent.
            for ((preset, case, run) in jobs) Log.i(TAG, org.json.JSONObject().put("case", case).put("brush", preset.id).put("run", run)
                .put("status", "INCONCLUSIVE").put("pass", false).put("reason", why).toString())
            jobs.clear()
            Log.i(TAG, "done ($why)")
            onDone()
        }
    }

    /** PP-b: the log names the device this run is on (read on the graphics thread, once the surface is up). */
    private fun logDevice() {
        val memory = android.app.ActivityManager.MemoryInfo()
        (canvas.context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(memory)
        canvas.queueEvent {
            Log.i(TAG, cc.joycreator.joybrush.core.bench.DeviceLine.of(android.os.Build.MODEL, android.os.Build.HARDWARE,
                android.opengl.GLES30.glGetString(android.opengl.GLES30.GL_RENDERER), android.opengl.GLES30.glGetString(android.opengl.GLES30.GL_VERSION),
                memory.totalMem shr 20, android.os.Build.VERSION.SDK_INT))
        }
    }

    private fun startAfterSurface() {
        // Let startup settle (paper bakes, first frames, media prewarm); then, when asked, most of the graphics memory is
        // taken away before the first stroke (`jb_gpu_hog_mb`: the lost-tile hunt).
        logDevice()
        ui.postDelayed({
            val hog = spec.gpuHogMb
            val begin = { if (hog == null) next() else canvas.benchHogGpu(hog) { said -> Log.i(TAG, said); next() } }
            if (spec.board == "animation") {
                val s = (minOf(480, (minOf(canvas.pageWidth, canvas.pageHeight) * 0.8).toInt()) / 8) * 8
                val rect = cc.joycreator.joybrush.core.doc.RectPx((canvas.pageWidth - s) / 2, (canvas.pageHeight - s) / 2, s, s)
                var n = 0
                canvas.editBoards { d -> cc.joycreator.joybrush.core.doc.BoardDocumentOps.createAnimation(d, "Bench animation", rect) { "bench-board-${++n}" } }
                // The read-back queues behind the edit, so its answer is also "the edit has been applied".
                canvas.benchState(readPixels = false) { st, err ->
                    val made = st?.doc?.boards?.firstOrNull { it.name == "Bench animation" }
                    Log.i(TAG, if (made != null) "board: an animation board ${made.rect.w} x ${made.rect.h} at (${made.rect.x}, ${made.rect.y}), ${made.frames.size} frame" else "board: NOT MADE: $err")
                    begin()
                }
            } else begin()
        }, spec.startMs)
    }

    private fun next() {
        val job = jobs.removeFirstOrNull() ?: run {
            runThen(ArrayDeque(spec.then)) {
                // The comparison holds the picture for a screenshot while the water runs on.
                if (spec.holdMs > 0) { Log.i(TAG, "hold ${spec.holdMs}"); ui.postDelayed({ Log.i(TAG, "done"); onDone() }, spec.holdMs) }
                else { Log.i(TAG, "done"); onDone() }
            }
            return
        }
        val (preset, case, run) = job
        if (case == "workingSaveHandoffProbe") {
            WorkingSaveProbe.run(canvas.context.cacheDir) { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) {
                    org.json.JSONObject().put("passed", false).put("error", result)
                }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "recordedCaptureProbe") { runRecordedCaptureCase(preset, case, run); return }
        if (case == "mediaAtlasBlockedProbe") {
            // ATLAS_ROOM_20261023 P2: water in blocks through a small atlas vs the window (MediaAtlasBlockedProbe).
            canvas.runMediaAtlasBlockedProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "mediaSeamProbe") {
            // The owner's oil hairlines 10-27: seams at tile boundaries, atlas vs window (MediaSeamProbe).
            canvas.runMediaSeamProbe(preset) { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "duplicateFailureProbe") {
            // R2-JB-01: a layer copy the phone has no memory for, on a layer with frames, a mask and strokes.
            DuplicateFailureBench(canvas, spec, run) { next() }.start()
            return
        }
        if (case == "lineWidthRedoProbe") {
            // L9: an editable line made wider, undone and redone; every step must be the exact picture it had.
            LineWidthRedoBench(canvas, spec, preset, run) { next() }.start()
            return
        }
        if (case == "lifeOpen") {
            // WC-b: draws nothing. With `jb_bench_life_keep` the real screen opens the drawing an earlier run left (after a kill);
            // the `then` steps (`digest reopened`) say what it holds.
            Log.i(TAG, "lifeOpen: nothing drawn; the drawing is as the working file opened it")
            ui.postDelayed({ next() }, spec.settleMs)
            return
        }
        if (case == "wcReopenProbe") {
            // WC-COMPLETE: Watercolour lines through a real save and reopen, the first edit after it, the fade interrupted.
            WatercolourReopenBench(canvas, spec, preset, run) { next() }.start()
            return
        }
        if (case == "wetSaveProbe") {
            // SAFE-b / J6: wet paint (a wash on the wet sheet, old-engine water still taking in a stroke) is in every save.
            WetSaveBench(canvas, spec, preset, run) { next() }.start()
            return
        }
        if (case == "washOverLinesProbe") {
            // ATLAS-SOLID C6: a watercolour wash on a layer that holds an editable line; the line stays a line.
            WashOverLinesBench(canvas, spec, preset, run) { next() }.start()
            return
        }
        if (case == "lostTileProbe") {
            canvas.runLostTileProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "mediaAtlasLedgerProbe") {
            // Atlas A2: the real park ledger, the same strokes in a roomy atlas and squeezed into `jb_atlas_slots` (6 x 4) with the park on
            // (MediaAtlasLedgerProbe); `jb_water_park_units` sets the park's size (24 if not given).
            canvas.runMediaAtlasLedgerProbe(preset, spec.atlasSlots ?: (6 to 4), spec.parkUnits?.takeIf { it > 0 } ?: 24) { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "mediaClipProbe") {
            // SEL-i: pencil, watercolour, oil across a soft selection edge: nothing outside changes, one undo (MediaClipProbe).
            canvas.runMediaClipProbe(preset) { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "mediaUndoProbe") {
            // The owner's oil seams 10-27: A, B, undo, redo, undo, C in the atlas (phone-sized and 6 x 4), looks exact (MediaUndoProbe).
            canvas.runMediaUndoProbe(preset) { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "wetSheetFailureProbe") {
            // Codex audit ENG-01/02: a wash survives no graphics memory at a cancel and at an undo or redo (WetSheetFailureProbe).
            canvas.runWetSheetFailureProbe(preset) { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "mediaFailureProbe") {
            // The owner's pink knife lines 10-31: a line whose frame fails, a line across it, nothing laid is lost (MediaFailureProbe).
            canvas.runMediaFailureProbe(preset) { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "liveSourceLeaseProbe") {
            // JB-5.20d LIVE-SOURCE: the live source lease vs the native end of the same stroke, on this GPU (LiveSourceLeaseProbe).
            canvas.runLiveSourceLeaseProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "mediaAtlasProbe") {
            // Media Atlas v2 B1: window vs atlas engines on this GPU, same frames, readback compare (MediaAtlasProbe).
            canvas.runMediaAtlasProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("pass", false).put("raw", result) }
                logRecordedReport(report.put("brush", preset.id).put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        // Unibrush U8: one stroke kept as a line, redrawn from its record by two recolour edits, compared tile for tile.
        if (case == "lineParity") {
            LineParityBench(canvas, spec, preset, run, { next() },
                { jobs.clear(); Log.i(TAG, "done (lineParity inconclusive; remaining jobs aborted)"); onDone() },
                atPenDown = { applySymmetry() }).start()
            return
        }
        // Unibrush U8: the same line moved, rotated, re-brushed, walked through undo and redo, saved; then reopened from nothing.
        if (case == "lineMatrix" || case == "lineReopen") {
            LineMatrixBench(canvas, spec, preset, run, case == "lineReopen", { next() },
                { jobs.clear(); Log.i(TAG, "done ($case inconclusive; remaining jobs aborted)"); onDone() }).start()
            return
        }
        val bakeOperator = when (case) {
            "recordedBakeProbe" -> "normal"
            "recordedSavedProbe" -> "normal"
            "recordedBakeEraseProbe" -> "erase"
            "recordedBakeBehindProbe" -> "behind"
            "recordedBakeMultiplyProbe" -> "multiply"
            "recordedBakeScreenProbe" -> "screen"
            else -> null
        }
        val jointProbe = case == "recordedJointProbe" || case == "recordedJointColdProbe"
        val promotionProbe = case == "recordedPromotionProbe" || case == "recordedPromotionRegionProbe" ||
            case == "recordedPromotionColdProbe" || case == "recordedColdPayloadProbe" || case == "recordedColdFailureProbe"
        val capturedCopy = case == "recordedCapturedCopyProbe"
        val capturedJoint = case == "recordedCapturedJointProbe"
        val watercolourEdits = case == "recordedWatercolourEditProbe"
        val watercolourOrdinary = case == "recordedWatercolourOrdinaryProbe"
        // 12-23: half an hour of painting with all three media, its delay, memory and heat over time, its paint checked as it goes.
        if (case == "mediaSoak") { MediaSoakBench(canvas, spec.soakMinutes, spec.settleMs) { next() }.start(); return }
        if (case == "cellSwapLiveProbe" || case == "boardDragLiveProbe") {
            // R2-JB-03, in the real canvas: oil on a sprite cell (or in an animation board's frame), the cells swapped (the
            // board dragged over itself) at once, oil again, undo and redo, then saved to a file and opened again.
            CellSwapLiveBench(canvas, spec, run, drag = case == "boardDragLiveProbe") { next() }.start()
            return
        }
        if (case == "cellPayloadProbe") {
            // R2-JB-03, second half: a sprite cell swap and a board dragged over itself keep their realistic-paint state.
            canvas.runCellPayloadProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("passed", false).put("error", result) }
                logRecordedReport(report.put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "framePayloadProbe") {
            // R2-JB-03: a duplicated frame keeps its realistic-paint state (a throwaway engine).
            canvas.runFramePayloadProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("passed", false).put("error", result) }
                logRecordedReport(report.put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "tweenProbe") {
            // TWEEN-LIVE: an in-between on screen and in export equals a real edit (a throwaway engine).
            canvas.runTweenProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("passed", false).put("error", result) }
                logRecordedReport(report.put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "paintLiftRegionProbe") {
            // SEL-g: a paint lift on a frame/board layer shows the hole it leaves (a throwaway engine).
            canvas.runPaintLiftRegionProbe { result ->
                val report = try { org.json.JSONObject(result) } catch (e: Exception) { org.json.JSONObject().put("passed", false).put("error", result) }
                logRecordedReport(report.put("case", case).put("run", run), preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "nativeFrameDuplicateProbe") {
            canvas.runNativeFrameDuplicateProbe { result ->
                val report = org.json.JSONObject(result).put("case", case).put("run", run)
                    .put("proofScope", "Disposable ordinary Ink frame duplicate, clipped physical bases, independent Delete and Undo/redo; no captured/joint, save/recovery, watercolor or production activation proof")
                logRecordedReport(report, preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        if (case == "recordedProbe" || bakeOperator != null || jointProbe || promotionProbe || capturedCopy || capturedJoint || watercolourEdits || watercolourOrdinary) {
            val probePreset = if (jointProbe || promotionProbe || capturedCopy || capturedJoint) preset.copy(
                opacity = cc.joycreator.joybrush.core.brush.Param(0.55f), blend = "normal")
            else if (bakeOperator == null) preset else preset.copy(
                version = if (bakeOperator == "multiply" || bakeOperator == "screen") maxOf(9, preset.version) else preset.version,
                opacity = cc.joycreator.joybrush.core.brush.Param(0.55f), blend = bakeOperator)
            val record = cc.joycreator.joybrush.core.stroke.StrokeRecord("recorded-probe", preset.id, 19L,
                0.2f, 1f, (0 until 24).map { i -> cc.joycreator.joybrush.core.input.PenSample(
                    if (bakeOperator == null && !jointProbe && !promotionProbe && !capturedCopy && !capturedJoint) 64f + i * 4f else 232f + i * 6f,
                    if (bakeOperator == null && !jointProbe && !promotionProbe && !capturedCopy && !capturedJoint) 96f + (i % 6) * 2f else 240f + (i % 6) * 5f, i * 16.0,
                    pressure = 0.7f, tilt = 0.4f, azimuth = 0.3f) }, colorArgb = 0xFF205CA9.toInt(), seq = 1,
                capturedPhysicalSource = if (capturedCopy || capturedJoint) cc.joycreator.joybrush.core.stroke.CapturedPhysicalSource(
                    cc.joycreator.joybrush.core.stroke.CaptureDomain(
                        cc.joycreator.joybrush.core.stroke.CaptureRect(0,0,512,512),
                        listOf(cc.joycreator.joybrush.core.stroke.CaptureRect(256,256,200,40))),
                    cc.joycreator.joybrush.core.stroke.SourcePlacement(-257,513)) else null)
            canvas.runRecordedReplayProbe(probePreset, record, bake = bakeOperator != null,
                openCold = case == "recordedSavedProbe" || case == "recordedJointColdProbe", joint = jointProbe,
                promotion = promotionProbe, regional = case == "recordedPromotionRegionProbe",
                coldLoad = case == "recordedPromotionColdProbe", capturedCopy = capturedCopy,
                coldPayload = case == "recordedColdPayloadProbe", coldFailures = case == "recordedColdFailureProbe",
                capturedJoint = capturedJoint, watercolourEdits = watercolourEdits,
                watercolourOrdinary = watercolourOrdinary) { result ->
                val report = org.json.JSONObject(result).put("brush", preset.id).put("case", case).put("run", run)
                if (!watercolourOrdinary) report
                    .put("fixtureOpacity", probePreset.opacity.base)
                    .put("fixtureBrushVersion", probePreset.version)
                    .put("fixtureBrushSize", probePreset.size.base)
                    .put("fixtureWatercolourSize", probePreset.watercolour?.size ?: org.json.JSONObject.NULL)
                report.put("proofScope", if (watercolourOrdinary) "Ordinary NativeLines Add/Replace, independent integer source-pixel translation, tint and Undo/redo; derived frozen grain/paperCut0 fixture. No selected lift/cache, physical fade, View save/recovery or owner-preset quality claim"
                        else if (watercolourEdits) "NativeLines add/lift/tint, actual coverage-cache counters, canonical RGBA8 equality and undo/redo; disposable engine, no View/Select/save/recovery/quality acceptance"
                        else if (capturedJoint) "Bound captured source Scene, native siblings, exact integer movement and public joint undo/redo; debug throwaway only, no live View/Select/save/recovery or quality claim"
                        else if (capturedCopy) "Disposable complete recipe pooling then captured-domain integer texel copy; no source Scene, live capture, Select, save/recovery, quality or performance claim"
                        else if (promotionProbe) "Actual native-base transfer, physical display and raw/legacy history; no live capture, Select, save/recovery, quality or performance claim"
                        else if (jointProbe) "Actual joint engine root/public undo/redo and canonical GPU sources/looks; no live recording, Select, save, quality or performance claim"
                        else if (bakeOperator == null) "Android replay adapter and ordered arithmetic; no live wiring or physical quality claim"
                        else "GPU source bake and public undo/redo on throwaway engine; no live display, save or physical quality claim")
                logRecordedReport(report, preset.id, case, run)
                ui.postDelayed({ next() }, spec.settleMs)
            }
            return
        }
        val samples = StrokeReplay.case(case, canvas.width, canvas.height)
        if (samples == null) { Log.w(TAG, "no case '$case'"); next(); return }
        val refusals = BenchRefusalObservation({ canvas.onRefused }, { canvas.onRefused = it })
        var terminal = false
        val timeout = Runnable {
            if (!terminal) {
                terminal = true
                refusals.close()
                jobs.clear() // Unknown GL completion: do not dispatch the next stroke.
                Log.i(TAG, org.json.JSONObject().put("brush", preset.id).put("case", case).put("run", run)
                    .put("status", "INCONCLUSIVE").put("reason", "Timed out awaiting the frame-stat observation")
                    .put("refusals", org.json.JSONArray(refusals.snapshot())).put("liftToFinalMs", org.json.JSONObject.NULL).toString())
                // Stops the instrument if its GL queue eventually resumes; this is NOT a final source receipt.
                canvas.finishFrameStats { }
                onDone()
            }
        }
        fun guarded(block: () -> Unit) {
            try { block() } catch (failure: Throwable) {
                terminal = true; ui.removeCallbacks(timeout); refusals.close(); throw failure
            }
        }
        ui.postDelayed(timeout, 30_000L)
        guarded {
            if (spec.clear) canvas.clearCanvas()
            val ended = preset.media?.let { m -> m.paste?.takeIf { spec.pasteEnds != null || spec.pasteTurns != null || spec.pasteCover != null || spec.pasteCarry != null || spec.pasteForce != null || spec.pasteSoft != null || spec.pasteVary != null || spec.pastePull != null || spec.pasteHeap != null || spec.pasteTaper != null }?.let { pb ->
                preset.copy(media = m.copy(paste = pb.copy(ends = spec.pasteEnds ?: pb.ends, turns = spec.pasteTurns ?: pb.turns, cover = spec.pasteCover ?: pb.cover, carry = spec.pasteCarry ?: pb.carry, force = spec.pasteForce ?: pb.force, soft = spec.pasteSoft ?: pb.soft, vary = spec.pasteVary ?: pb.vary, pull = spec.pastePull ?: pb.pull, heap = spec.pasteHeap ?: pb.heap, taper = spec.pasteTaper ?: pb.taper))) } } ?: preset
            val wanted = spec.wetness?.let { w -> ended.media?.let { m -> ended.copy(media = m.copy(wetness = w)) } } ?: ended
            canvas.preset = wanted
            spec.colors.getOrNull(spec.cases.indexOf(case))?.let { canvas.colorArgb = it }
            // A contact-sheet cell takes the colours in turn, one a brush.
            if (spec.colors.isNotEmpty() && (case.startsWith("setA") || case.startsWith("setB"))) case.drop(4).toIntOrNull()?.let { canvas.colorArgb = spec.colors[it % spec.colors.size] }
            applySymmetry()   // again before every stroke: the screen's own guide settings write over it when they load
            spec.zooms.getOrNull(spec.cases.indexOf(case))?.let { canvas.view.zoom = it; canvas.requestRender(); Log.i(TAG, "view zoom: $it") }
            // The screen puts the person's own saved brush in hand when it finishes loading (applyTool), which can land in
            // this wait: the stroke would then be drawn with that brush and reported as [preset]. Look before pen-down,
            // set the run's brush again and wait again; what was really in hand goes into the report.
            fun whenInHand(triesLeft: Int, go: () -> Unit) {
                ui.postDelayed({ if (!terminal) guarded {
                    val other = BenchBrushInHand.mismatch(wanted, canvas.preset)
                    if (other != null && triesLeft > 0) {
                        Log.i(TAG, "brush: $other before pen-down; set again")
                        canvas.preset = wanted
                        if (preset.id.startsWith("unibrush.")) canvas.brushPngs = UnibrushResources()::pngs
                        spec.lines?.let { canvas.editableLines = it }
                        whenInHand(triesLeft - 1, go)
                    } else go()
                } }, pickWaitMs)
            }
            brushMismatch = null
            whenInHand(5) {
                canvas.startFrameStats { if (!terminal) guarded {
                    StrokeReplay.play(canvas, samples, canvas.frameStats, onDown = {
                        spec.editableLines?.let { canvas.editableLines = it }
                        brushMismatch = BenchBrushInHand.mismatch(wanted, canvas.preset)
                        Log.i(TAG, "pen down: $case")   // the kill walk ends the app in the middle of this stroke
                    }, onUp = {
                        if (spec.fullTail) { terminal = true; ui.removeCallbacks(timeout); refusals.close(); waitForFullTail(preset, case, run, samples.size) }
                        else ui.postDelayed({ if (!terminal) guarded {
                            canvas.finishFrameStats { summary -> if (!terminal) {
                                terminal = true; ui.removeCallbacks(timeout); refusals.close()
                                if (spec.frameLog) canvas.frameStats.frameLines().forEach { Log.i(TAG, "frame ${preset.id} $run $it") }
                                report(preset, case, run, samples.size, summary, refusals = refusals.snapshot())
                                ui.postDelayed({ next() }, spec.settleMs)
                            } }
                        } }, TAIL_MS)
                    })
                } }
            }
        }
    }

    /** What was in hand at the last pen-down when it was not the run's brush ([BenchBrushInHand]); null = the right brush. */
    private var brushMismatch: String? = null

    private data class TailObservation(val enabled: Boolean, val observedIdleAfterUpMs: Long?)

    /** Polls existing idle telemetry only; never settles or cancels the watercolour fade. */
    private fun waitForFullTail(preset: BrushPreset, case: String, run: Int, samples: Int) {
        val upAtMs = android.os.SystemClock.uptimeMillis()
        val deadline = upAtMs + FULL_TAIL_TIMEOUT_MS
        var consecutiveIdle = 0
        var phase = "idle_observation"
        var terminal = false // Poll callbacks and the watchdog are serialized on the UI thread.
        lateinit var deadlineWatchdog: Runnable

        fun stopWithoutSummary() {
            // The GL queue may be stalled too. Ask it to stop recording, but do not wait or invent metrics.
            canvas.finishFrameStats { }
            jobs.clear()
            onDone()
        }

        fun fail(reason: String, errorClass: String? = null) {
            if (terminal) return
            terminal = true
            ui.removeCallbacks(deadlineWatchdog)
            val errorField = errorClass?.let { ",\"errorClass\":\"$it\"" } ?: ""
            val scope = when {
                reason == "full_tail_telemetry_error" -> "recorded-down-through-telemetry-error"
                phase == "idle_observation" -> "recorded-down-through-timeout-no-idle-confirmation"
                else -> "idle-confirmed-but-frame-stats-snapshot-did-not-complete"
            }
            Log.e(TAG, "{\"error\":\"$reason\",\"phase\":\"$phase\"$errorField," +
                "\"measurementScope\":\"$scope\",\"tailPollIntervalMs\":$FULL_TAIL_POLL_MS," +
                "\"tailTimeoutMs\":$FULL_TAIL_TIMEOUT_MS,\"tailIdleConfirmations\":$FULL_TAIL_IDLE_CONFIRMATIONS," +
                "\"editableLines\":${canvas.editableLines}}")
            stopWithoutSummary()
        }

        deadlineWatchdog = Runnable { fail("full_tail_deadline") }
        ui.postAtTime(deadlineWatchdog, deadline)

        fun poll() {
            if (terminal || phase != "idle_observation") return
            canvas.benchState(readPixels = false) { state, error ->
                if (terminal || phase != "idle_observation") return@benchState
                if (error != null || state == null) {
                    fail("full_tail_telemetry_error", error?.javaClass?.simpleName ?: "missing_state")
                    return@benchState
                }
                consecutiveIdle = if (state.idle && !canvas.strokeInProgress) consecutiveIdle + 1 else 0
                val now = android.os.SystemClock.uptimeMillis()
                when {
                    consecutiveIdle >= FULL_TAIL_IDLE_CONFIRMATIONS -> {
                        phase = "stats_snapshot"
                        // Replace the idle-observation watchdog with a snapshot watchdog at the same absolute deadline.
                        ui.removeCallbacks(deadlineWatchdog)
                        ui.postAtTime(deadlineWatchdog, deadline)
                        canvas.finishFrameStats { summary ->
                            if (terminal) return@finishFrameStats
                            terminal = true
                            ui.removeCallbacks(deadlineWatchdog)
                            report(preset, case, run, samples, summary, TailObservation(true, now - upAtMs))
                            ui.postDelayed({ next() }, spec.settleMs)
                        }
                    }
                    now >= deadline -> fail("full_tail_deadline")
                    else -> ui.postDelayed({ poll() }, FULL_TAIL_POLL_MS)
                }
            }
        }
        ui.postDelayed({ poll() }, FULL_TAIL_POLL_MS)
    }

    private fun finishStats(preset: BrushPreset, case: String, run: Int, samples: Int, tail: TailObservation) {
        canvas.finishFrameStats { s ->
            report(preset, case, run, samples, s, tail)
            ui.postDelayed({ next() }, spec.settleMs)
        }
    }

    private fun runRecordedCaptureCase(preset: BrushPreset, case: String, run: Int) {
        val terminal = java.util.concurrent.atomic.AtomicBoolean(false)
        val priorObserver = canvas.onDiagnosticStrokeCapture
        val priorPreset = canvas.preset
        val priorColor = canvas.colorArgb
        val priorBrush = canvas.brush
        val diagnosticBrush = priorBrush.copy(erase = false)
        val diagnosticColor = spec.colors.getOrNull(spec.cases.indexOf(case)) ?: 0xFF356DAB.toInt()
        var observer: ((JbCanvasView.DiagnosticStrokeCaptureResult) -> Unit)? = null
        var latched: JbCanvasView.DiagnosticStrokeCaptureResult? = null
        var captureCallbacks = 0
        var upDispatched = false
        var phase = "admission"
        fun restoreObserver() {
            if (canvas.onDiagnosticStrokeCapture === observer) canvas.onDiagnosticStrokeCapture = priorObserver
        }
        fun restoreBrushUi() {
            restoreObserver()
            if (canvas.preset === preset) canvas.preset = priorPreset
            if (canvas.colorArgb == diagnosticColor) canvas.colorArgb = priorColor
            if (canvas.brush == diagnosticBrush) canvas.brush = priorBrush
        }
        lateinit var timeout: Runnable
        fun finish(report: org.json.JSONObject, abort: Boolean = false) {
            if (!terminal.compareAndSet(false, true)) return
            ui.removeCallbacks(timeout)
            restoreBrushUi()
            report.put("brush", preset.id).put("case", case).put("run", run)
                .put("motionEventFixtureSampleCount", 24).put("motionEventFixtureDurationMs", 384)
                .put("motionEventFixturePressure", 0.7).put("motionEventFixtureTilt", 0.4)
                .put("motionEventFixtureOrientation", 0.3).put("captureCallbackCount", captureCallbacks)
                .put("upDispatchCompleted", upDispatched)
                .put("proofScope", "Synthetic MotionEvent dispatch through actual live raw capture and legacy GPU commit; exact captured replay parity only, no recording/Select/save activation")
            logRecordedReport(report, preset.id, case, run)
            if (abort) {
                // A timed-out GL operation might already be executing. Stop this bench sequence so
                // another synthetic stroke is not started while its eventual cleanup is pending.
                jobs.clear()
                Log.i(TAG, "done (inconclusive captured parity timeout; remaining jobs aborted)")
                onDone()
            } else ui.postDelayed({ next() }, spec.settleMs)
        }
        fun inconclusive(reason: String, abort: Boolean = false) {
            finish(org.json.JSONObject().put("probe", "recordedCaptureParity").put("passed", false)
                .put("inconclusive", true).put("phase", phase).put("failure", reason), abort)
        }
        timeout = Runnable { inconclusive("Captured parity bench timed out while waiting for $phase", abort = true) }
        ui.postDelayed(timeout, 30_000L)
        try {
            // An ordinary clear is queued first. Admission subsequently checks the actual EMPTY
            // physical target on GL before any DOWN; a fixed delay alone never grants admission.
            canvas.preset = preset
            // In the real screen (jb_bench_life) the host sets the switch from its own saved choice after this runner starts.
            spec.editableLines?.let { canvas.editableLines = it }
            canvas.brush = diagnosticBrush
            canvas.colorArgb = diagnosticColor
            canvas.clearCanvas()
            canvas.prepareRecordedCaptureProbe { ticket, reason ->
                try {
                if (!terminal.get()) {
                    if (ticket == null) {
                        inconclusive(reason ?: "No actual empty-plane admission", abort = reason?.contains("timed out") == true)
                    } else {
                        phase = "actual MotionEvent DOWN/MOVE/UP capture"
                        observer = { result ->
                            if (!terminal.get()) {
                                captureCallbacks++
                                latched = if (captureCallbacks == 1) result else
                                    JbCanvasView.DiagnosticStrokeCaptureResult.Refused("Diagnostic contact delivered multiple results")
                            }
                        }
                        canvas.onDiagnosticStrokeCapture = observer
                        val cx = canvas.width * 0.5f
                        val cy = canvas.height * 0.5f
                        val samples = (0 until 24).map { i ->
                            val t = i / 23f
                            StrokeReplay.Sample(cx + (t - 0.5f) * 92f, cy + (t - 0.5f) * 12f,
                                0.7f, 0.4f, 0.3f, i * (384.0 / 23.0))
                        }
                        StrokeReplay.play(canvas, samples, null, onDown = {}, onUp = {
                            upDispatched = true
                            // Completion result is latched by the contact's original observer during
                            // dispatch of UP. Restore it only AFTER that dispatch, then queue GL parity
                            // behind endStroke. No assertion mistakes a raw UI callback for GPU truth.
                            restoreBrushUi()
                            if (!terminal.get()) when (val result = latched) {
                                is JbCanvasView.DiagnosticStrokeCaptureResult.Captured -> {
                                    phase = "queued actual legacy GPU commit/settlement/parity"
                                    canvas.runRecordedCaptureProbe(ticket, result) { json ->
                                        if (!terminal.get()) {
                                            val report = try { org.json.JSONObject(json) } catch (e: Exception) {
                                                org.json.JSONObject().put("passed", false).put("inconclusive", true)
                                                    .put("failure", "Captured parity returned invalid JSON: ${e.message}")
                                            }
                                            finish(report, abort = report.optBoolean("callbackTimeout", false))
                                        }
                                    }
                                }
                                is JbCanvasView.DiagnosticStrokeCaptureResult.Refused -> inconclusive(result.reason)
                                null -> inconclusive("Actual UP produced no latched captured record; no parity/activation claimed")
                            }
                        })
                    }
                }
                } catch (e: Exception) {
                    inconclusive("Captured parity admission callback ${e.javaClass.simpleName}: ${e.message}")
                }
            }
        } catch (e: Exception) {
            inconclusive("Captured parity bench ${e.javaClass.simpleName}: ${e.message}")
        }
    }


    /** Android truncates large single log messages. Preserve the exact UTF8 report across chunks. */
    private fun logRecordedReport(report: org.json.JSONObject, brush: String, case: String, run: Int) {
        val json = report.toString()
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (bytes.size <= 3000) { Log.i(TAG, json); return }
        val parts = (bytes.size + 999) / 1000
        repeat(parts) { part ->
            val data = bytes.copyOfRange(part * 1000, minOf(bytes.size, (part + 1) * 1000))
            Log.i(TAG, org.json.JSONObject().put("recordedProbeChunk", true).put("brush", brush)
                .put("case", case).put("run", run).put("part", part).put("parts", parts)
                .put("dataBase64", android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP)).toString())
        }
    }

    private fun report(p: BrushPreset, case: String, run: Int, samples: Int, s: FrameStats.Summary,
                       tail: TailObservation = TailObservation(false, null), refusals: List<String> = emptyList()) {
        fun f(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun pct(x: FrameStats.Pct?) = if (x == null) "null" else "{\"p50\":${f(x.p50)},\"p95\":${f(x.p95)},\"max\":${f(x.max)},\"mean\":${f(x.mean)}}"
        val encoded = cc.joycreator.joybrush.core.brush.BrushJson.encode(p)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(encoded.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val observation = org.json.JSONObject()
            .put("status", if (refusals.isNotEmpty() || s.strokeFrames == 0 || brushMismatch != null) "INCONCLUSIVE" else "CONTACT_TIMING_ONLY")
            .put("brushInHand", brushMismatch ?: "as asked")
            .put("refusals", org.json.JSONArray(refusals)).put("effectiveBrushSizePx", p.size.base)
            .put("requestedSizePx", spec.sizeOverridePx ?: org.json.JSONObject.NULL)
            .put("effectiveSpacing", p.spacing).put("flowBase", p.flow.base).put("brushJsonSha256", digest)
            .put("liftToFinalMs", org.json.JSONObject.NULL)
            .put("finalCompletion", "Unavailable: no atomic final-publication receipt on the public bench API")
            .put("scope", "FrameStats contact timing; no final output, editable lift, or quality acceptance claim")
        // Each phase on its own line as well: the one-line report is cut at logcat's 4 K, which lost most phases.
        for ((k, v) in s.phases) Log.i(TAG, "phase ${p.id} $case $k ${pct(v)}")
        Log.i(TAG, "{\"observation\":$observation,\"legacy\":${spec.legacy},\"brush\":\"${p.id}\",\"case\":\"$case\",\"run\":$run,\"samples\":$samples," +
            "\"frames\":${s.frames},\"strokeFrames\":${s.strokeFrames},\"firstFrameMs\":${f(s.firstFrameMs)}," +
            "\"busyMs\":${pct(s.busy)},\"workMs\":${pct(s.work)},\"mediaMs\":${pct(s.media)},\"displayMs\":${pct(s.display)}," +
            "\"finishMs\":${pct(s.finish)},\"simMs\":${pct(s.sim)},\"flushMs\":${pct(s.flush)},\"gapMs\":${pct(s.gap)},\"latencyMs\":${pct(s.latency)}," +
            "\"gapsOver17\":${s.over17},\"gapsOver34\":${s.over34},\"mediaFrames\":${s.mediaFrames}," +
            "\"windowMoves\":${s.mediaWindowMoves},\"windowLoads\":${s.mediaWindowLoads}," +
            "\"editableLines\":${canvas.editableLines},\"fullTail\":${tail.enabled}," +
            "\"tailPollIntervalMs\":${if (tail.enabled) FULL_TAIL_POLL_MS else "null"}," +
            "\"tailTimeoutMs\":${if (tail.enabled) FULL_TAIL_TIMEOUT_MS else "null"}," +
            "\"tailIdleConfirmations\":${if (tail.enabled) FULL_TAIL_IDLE_CONFIRMATIONS else "null"}," +
            "\"observedIdleAfterUpMs\":${tail.observedIdleAfterUpMs ?: "null"}," +
            "\"tailTimedOut\":false," +
            "\"measurementScope\":\"${if (tail.enabled) "recorded-down-through-two-idle-confirmations" else "stroke-plus-fixed-250ms-tail"}\"," +
            "\"fullSpanFrames\":${s.fullSpanFrames},\"fullSpanBusyMs\":${pct(s.fullSpanBusy)}," +
            "\"finalRecordedFrameEndAfterUpMs\":${f(s.finalRecordedFrameEndAfterUpMs)}," +
            "\"phasesMs\":{" + s.phases.entries.joinToString(",") { (k, v) -> "\"$k\":${pct(v)}" } + "}," +
            "\"memory\":${s.memory ?: "null"},\"device\":${deviceMemory()}}")
    }

    /** The phone's memory as Android reports it (bench only): what a bigger media atlas could use. */
    private fun deviceMemory(): String {
        val am = canvas.context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return "{\"availMem\":${mi.availMem},\"totalMem\":${mi.totalMem},\"threshold\":${mi.threshold},\"lowMemory\":${mi.lowMemory}," +
            "\"memoryClassMb\":${am.memoryClass},\"largeMemoryClassMb\":${am.largeMemoryClass}," +
            "\"nativeHeapAllocated\":${android.os.Debug.getNativeHeapAllocatedSize()}}"
    }

    companion object {
        const val TAG = "JoyBrushPerf"
        private const val TAIL_MS = 250L
        /** Brush set to first touch (ms). `jb_bench_pick_wait` (EVD-l2): a person takes about a second, the default bench 300 ms. */
        @Volatile var pickWaitMs = 300L
        private const val SETTLE_MS = 800L
        private const val FULL_TAIL_POLL_MS = 100L
        private const val FULL_TAIL_TIMEOUT_MS = 5_000L
        private const val FULL_TAIL_IDLE_CONFIRMATIONS = 2
        /** IMP-a: the brush read from `jb_bench_brush_file` for the run being set up; null when none was asked for. */
        @Volatile private var fileBrush: cc.joycreator.joybrush.androidkit.brush.BrushFile.Read? = null

        /** The bench request in [intent], or null: debug builds only, and only when asked for. */
        /** A number given as text (`--es name 1.5`) or as a float (`--ef`); null when the extra is absent. */
        private fun number(intent: Intent, name: String): Double? =
            if (!intent.hasExtra(name)) null else intent.getStringExtra(name)?.toDoubleOrNull() ?: intent.getFloatExtra(name, 0f).toDouble()

        fun spec(intent: Intent?, info: ApplicationInfo): Spec? {
            if (intent == null || info.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
            val cases = intent.getStringExtra("jb_bench") ?: return null
            // `jb_palm`: every pen gesture of the benches that play through the window has a hand resting beside it.
            SelectGestures.palm = intent.getBooleanExtra("jb_palm", false)
            // ATL-k: the drawing may grow past the line a phone can open again, to measure what happens there (debug builds only).
            if (intent.getBooleanExtra("jb_reopen_line_off", false)) cc.joycreator.joybrush.core.layers.LayerBudget.reopenLineOn = false
            fun list(s: String?) = s?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            // `jb_bench_brush_file`: a .brush.json in the app's own files folder (Android/data/<app>/files/), read for this run.
            fileBrush = intent.getStringExtra("jb_bench_brush_file")?.let { name ->
                val f = java.io.File(android.os.Environment.getExternalStorageDirectory(), "Android/data/${info.packageName}/files/${java.io.File(name).name}")
                try {
                    cc.joycreator.joybrush.androidkit.brush.BrushFile.read(f.readText()).also { Log.i(TAG, "brush file: ${it.preset.id} \"${it.preset.name}\" (${it.preset.sourceFormat})") }
                } catch (e: Exception) { Log.e(TAG, "brush file ${f.name} not read: ${e.message}"); null }
            }
            // `jb_shader_dir`: shaders pushed to the app's own files folder stand in for the packaged ones (tuning a shader
            // on the phone without a build). Set before the graphics thread compiles anything.
            cc.joycreator.joybrush.androidkit.gl.ShaderLibrary.overrideDir = if (!intent.getBooleanExtra("jb_shader_dir", false)) null
                else java.io.File(android.os.Environment.getExternalStorageDirectory(), "Android/data/${info.packageName}/files/jb_shaders")
            // `jb_bench_media_prepare=false`: the EVD-l control (no atlas made at brush pick; the first media stroke makes it).
            cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas.prepareOnPick = intent.getBooleanExtra("jb_bench_media_prepare", true)
            cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas.warmOnPick = intent.getBooleanExtra("jb_bench_media_warm", true)
            pickWaitMs = intent.getLongExtra("jb_bench_pick_wait", 300L).coerceIn(0L, 10_000L)
            return Spec(list(cases), list(intent.getStringExtra("jb_bench_brushes")).ifEmpty { listOf(if ("matrix" in list(cases)) "all" else "ink") },
                intent.getIntExtra("jb_bench_runs", 3).coerceIn(1, 20), intent.getBooleanExtra("jb_bench_clear", true),
                intent.getBooleanExtra("jb_media_legacy", false),
                colors = list(intent.getStringExtra("jb_bench_colors")).map { android.graphics.Color.parseColor(it) },
                slope = intent.getStringExtra("jb_slope")?.split(",")?.mapNotNull { it.trim().toFloatOrNull() }?.takeIf { it.size == 2 }?.toFloatArray(),
                wetness = intent.getIntExtra("jb_wetness", -1).takeIf { it >= 0 },
                wetSubsteps = intent.getIntExtra("jb_wet_substeps", -1).takeIf { it in 1..16 },
                holdMs = intent.getLongExtra("jb_hold_ms", 0L), settleMs = intent.getLongExtra("jb_settle_ms", 800L),
                matrixBoards = list(intent.getStringExtra("jb_matrix_boards")), matrixFrom = intent.getIntExtra("jb_matrix_from", 0),
                matrixTo = intent.getIntExtra("jb_matrix_to", Int.MAX_VALUE), water = intent.getStringExtra("jb_water"),
                atlas = if (intent.hasExtra("jb_media_atlas")) intent.getBooleanExtra("jb_media_atlas", false) else null,
                pasteSpacing = intent.getStringExtra("jb_paste_spacing")?.toDoubleOrNull(),
                pasteHeapEvery = intent.getIntExtra("jb_paste_heap_every", 0).takeIf { it > 0 },
                pasteBands = intent.getIntExtra("jb_paste_bands", 0).takeIf { it > 0 },
                copyTwo = if (intent.hasExtra("jb_copy_two")) intent.getBooleanExtra("jb_copy_two", true) else null,
                bandBatch = if (intent.hasExtra("jb_band_batch")) intent.getBooleanExtra("jb_band_batch", true) else null,
                soakMinutes = intent.getFloatExtra("jb_soak_minutes", 30f).toDouble(),
                huntCases = list(intent.getStringExtra("jb_hunt_cases")),
                bladeWide = if (intent.hasExtra("jb_blade_wide")) intent.getBooleanExtra("jb_blade_wide", true) else null,
                hairAtOnce = if (intent.hasExtra("jb_hair_at_once")) intent.getBooleanExtra("jb_hair_at_once", true) else null,
                stepsAtOnce = if (intent.hasExtra("jb_steps_at_once")) intent.getBooleanExtra("jb_steps_at_once", true) else null,
                pairBands = if (intent.hasExtra("jb_pair_bands")) intent.getBooleanExtra("jb_pair_bands", true) else null,
                glBinaries = if (intent.hasExtra("jb_gl_binaries")) intent.getBooleanExtra("jb_gl_binaries", true) else null,
                coarseWater = if (intent.hasExtra("jb_coarse_water")) intent.getBooleanExtra("jb_coarse_water", true) else null,
                fastPaint = if (intent.hasExtra("jb_fast_paint")) intent.getBooleanExtra("jb_fast_paint", true) else null,
                quickTilt = if (intent.hasExtra("jb_quick_tilt")) intent.getBooleanExtra("jb_quick_tilt", true) else null,
                poolRates = if (intent.hasExtra("jb_pool_rates")) intent.getBooleanExtra("jb_pool_rates", true) else null,
                coarseRun = if (intent.hasExtra("jb_coarse_run")) intent.getBooleanExtra("jb_coarse_run", true) else null,
                pasteDetail = intent.getBooleanExtra("jb_paste_detail", false),
                pasteWithout = intent.getIntExtra("jb_paste_without", 0), stepCost = intent.getBooleanExtra("jb_step_cost", false),
                atlasRows = if (intent.hasExtra("jb_atlas_rows")) intent.getIntExtra("jb_atlas_rows", 0) else null,
                waterJobs = if (intent.hasExtra("jb_water_jobs")) intent.getBooleanExtra("jb_water_jobs", true) else null,
                waterBudgetK = intent.getIntExtra("jb_water_budget_k", -1).takeIf { it > 0 },
                wetSheet = if (intent.hasExtra("jb_wet_sheet")) intent.getBooleanExtra("jb_wet_sheet", false) else null,
                sheetCell = intent.getIntExtra("jb_sheet_cell", -1).takeIf { it in 1..8 },
                zoom = intent.getStringExtra("jb_bench_zoom")?.toFloatOrNull()?.takeIf { it > 0f },
                zooms = list(intent.getStringExtra("jb_bench_zooms")).mapNotNull { it.toFloatOrNull()?.takeIf { z -> z > 0f } },
                sheetPrintHoldMs = intent.getLongExtra("jb_sheet_print_hold_ms", 0L).coerceIn(0L, 120_000L),
                sheetLong = intent.getIntExtra("jb_sheet_long", -1).takeIf { it in 256..2048 },
                sheetGrain = intent.getStringExtra("jb_sheet_grain")?.toDoubleOrNull()?.coerceIn(0.0, 4.0),
                sheetPlain = intent.getBooleanExtra("jb_sheet_plain", false),
                gpuHogMb = intent.getIntExtra("jb_gpu_hog_mb", -1).takeIf { it > 0 },
                sheetCut = if (intent.hasExtra("jb_sheet_cut")) intent.getBooleanExtra("jb_sheet_cut", true) else null,
                saveLevel = intent.getIntExtra("jb_save_level", -1).takeIf { it >= 0 },
                savePaintMb = intent.getIntExtra("jb_save_paint_mb", -1).takeIf { it > 0 },
                streamSaves = intent.getBooleanExtra("jb_stream_saves", false),
                sheetWave = intent.getStringExtra("jb_sheet_wave")?.toDoubleOrNull()?.coerceIn(0.0, 4.0),
                under = intent.getStringExtra("jb_bench_under")?.takeIf { it.isNotBlank() },
                layerBlend = intent.getStringExtra("jb_layer_blend")?.takeIf { it.isNotBlank() },
                stick = intent.getStringExtra("jb_stick")?.takeIf { it.isNotBlank() },
                then = intent.getStringExtra("jb_bench_then")?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                board = intent.getStringExtra("jb_bench_board"),
                wcWholeTiles = intent.getBooleanExtra("jb_wc_whole_tiles", false),
                wetFibres = if (intent.hasExtra("jb_wet_fibres")) intent.getStringExtra("jb_wet_fibres")?.toDoubleOrNull() ?: intent.getFloatExtra("jb_wet_fibres", 0f).toDouble() else null,
                wetPores = number(intent, "jb_wet_pores"),
                wetBleed = number(intent, "jb_wet_bleed"),
                wetTune = intent.getStringExtra("jb_wet_tune")?.split(',')?.mapNotNull { p ->
                    val kv = p.split('='); kv.getOrNull(1)?.trim()?.toDoubleOrNull()?.let { kv[0].trim() to it } }?.toMap().orEmpty(),
                wetFibresOn = if (intent.hasExtra("jb_wet_fibres_on")) intent.getBooleanExtra("jb_wet_fibres_on", false) else null,
                paper = intent.getStringExtra("jb_bench_paper"),
                wetFibreAngle = intent.getStringExtra("jb_wet_fibre_angle"),
                wcFinishCheck = intent.getBooleanExtra("jb_wc_finish_check", false),
                stampSkip = intent.getBooleanExtra("jb_stamp_skip", true),
                stampCheck = intent.getBooleanExtra("jb_stamp_check", false),
                frameLog = intent.getBooleanExtra("jb_frame_log", false),
                liftOld = intent.getBooleanExtra("jb_lift_old", false),
                dryThin = intent.getStringExtra("jb_dry_thin")?.toDoubleOrNull(),
                wcBreakReopen = intent.getBooleanExtra("jb_wc_break_reopen", false),
                mediaBudgetMb = intent.getIntExtra("jb_media_budget_mb", -1).takeIf { it > 0 },
                dropDry = if (intent.hasExtra("jb_drop_dry")) intent.getBooleanExtra("jb_drop_dry", true) else null,
                parkUnits = intent.getIntExtra("jb_water_park_units", -1).takeIf { it >= 0 },
                parkAll = intent.getBooleanExtra("jb_park_all", false),
                startMs = intent.getLongExtra("jb_start_ms", 1500L).coerceIn(0L, 60_000L),
                fullTail = intent.getBooleanExtra("jb_full_tail", false),
                editableLines = if (intent.hasExtra("jb_editable_lines")) intent.getBooleanExtra("jb_editable_lines", false) else null,
                selectRunId = intent.getStringExtra("jb_select_run_id").orEmpty(),
                pasteEnds = cc.joycreator.joybrush.core.media.EndsMode.of(intent.getStringExtra("jb_paste_ends")),
                pasteTurns = cc.joycreator.joybrush.core.media.TurnMode.of(intent.getStringExtra("jb_paste_turns")),
                pasteCover = intent.getStringExtra("jb_paste_cover")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                pasteCarry = intent.getStringExtra("jb_paste_carry")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                pasteForce = intent.getStringExtra("jb_paste_force")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                pasteSoft = intent.getStringExtra("jb_paste_soft")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                pasteVary = intent.getStringExtra("jb_paste_vary")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                pasteTaper = intent.getStringExtra("jb_paste_taper")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                pastePull = intent.getStringExtra("jb_paste_pull")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                pasteHeap = intent.getStringExtra("jb_paste_heap")?.toDoubleOrNull()?.coerceIn(0.0, 1.0),
                symmetry = intent.getIntExtra("jb_symmetry", -1).takeIf { it == 0 || it in 2..16 },
                keepsWater = intent.getBooleanExtra("jb_keeps_water", false),
                groundPick = intent.getFloatExtra("jb_ground_pick", -1f).takeIf { it in 0f..1f },
                lines = if (intent.hasExtra("jb_lines")) intent.getBooleanExtra("jb_lines", false) else null,
                failLiftRedraw = intent.getBooleanExtra("jb_lift_fail", false),
                lineStroke = intent.getStringExtra("jb_line_stroke") ?: "slowC",
                sizeOverridePx = if (intent.hasExtra("jb_bench_size_px")) intent.getFloatExtra("jb_bench_size_px", Float.NaN) else null,
                atlasSlots = intent.getStringExtra("jb_atlas_slots")?.split('x')?.mapNotNull { it.trim().toIntOrNull() }
                    ?.takeIf { it.size == 2 && it[0] in 2..16 && it[1] in 2..16 }?.let { it[0] to it[1] })
        }
    }
}
