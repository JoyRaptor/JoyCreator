package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.bench.StrokeReplay
import cc.joycreator.joybrush.androidkit.gl.media.WetSheet
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_PASTE
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.shape.Pt
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Water and its kin move what is there and lay no colour: over a dried wash a stroke of theirs may leave the picture as it was. */
/** Cases run only when named (`jb_hunt_cases`). */
private val ONLY_ASKED = setOf("erase", "lift", "open", "frame", "switch")
private val LAYS_NO_COLOUR = setOf("media:wet:Water", "media:wet:Wet paper", "media:wet:Thirsty", "media:wet:Edge softener")

/**
 * `paintHunt` (2026-12-24): every pencil, watercolour, oil and knife brush, interrupted at the worst moments: undo and redo
 * in the middle of wet paint, another layer picked mid-stroke, the app paused and its window taken away or resized
 * mid-stroke, no graphics memory, mirrors, a Tile board, smudge and eraser over wet paint, and a drawing of many layers
 * saved to a real file and opened again.
 *
 * The rules asked are what a person sees: one press of Undo takes back one stroke and gives the very picture before it;
 * nothing changes on a layer nobody painted; what was painted is still there; a reopened drawing is the drawing saved.
 *
 * `jb_bench_brushes`: starts of brush ids, each with an optional share `#k/n` ("media:wet:#0/3"); `jb_wet_sheet` picks the
 * watercolour engine; `jb_hunt_cases` some of the cases. One JSON line a brush. The hunt runs on its own thread and asks
 * the UI thread for each step.
 */
class PaintHuntBench(private val canvas: JbCanvasView, private val spec: BenchRunner.Spec, private val onDone: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val refused = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private lateinit var problems: ArrayList<String>
    private lateinit var notes: JSONObject
    private var w = 0f
    private var h = 0f
    private val all = BrushLibrary.builtIn()
    private val file = java.io.File(canvas.context.cacheDir, "bench-paint-hunt.joybrush")

    private class Stop(why: String) : Exception(why)

    fun start() = BenchSurfaceWait({ canvas.surfaceReady && canvas.width != 0 }, { d, step -> ui.postDelayed({ step() }, d) },
        { SystemClock.uptimeMillis() }, { Log.i(TAG, it) }).await({ ui.postDelayed({ hunt() }, spec.startMs) }) { why ->
        Log.i(TAG, "paintHunt TOTAL brushes=0 failed=1 ($why)"); onDone() }

    private fun hunt() {
        val brushes = spec.brushes.flatMap { ask ->
            val hits = all.filter { it.engine == ENGINE_MEDIA && (ask == "all" || it.id.startsWith(ask.substringBefore('#'))) }
            val share = ask.substringAfter('#', "").split('/').mapNotNull { it.toIntOrNull() }
            if (share.size == 2) hits.filterIndexed { i, _ -> i % share[1] == share[0] } else hits
        }.distinctBy { it.id }
        spec.wetSheet?.let { WetSheet.enabled = it }
        canvas.onRefused = { refused += it }
        canvas.benchWatch = true
        w = canvas.width.toFloat(); h = canvas.height.toFloat()   // the whole window: strokes keep their places while it is resized
        val (oldW, oldH) = canvas.layoutParams.width to canvas.layoutParams.height
        Thread({
            var failed = 0
            for (b in brushes) {
                problems = ArrayList(); notes = JSONObject()
                val t0 = SystemClock.elapsedRealtime()
                Log.i(TAG, "paintHunt start ${b.id}")
                for ((name, case) in cases) if (if (spec.huntCases.isEmpty()) name !in ONLY_ASKED else name in spec.huntCases) {
                    canvas.benchErrors.clear(); refused.clear()
                    val at = SystemClock.elapsedRealtime()
                    try { case(b) } catch (e: Stop) { problems += "$name: ${e.message}" }
                    catch (e: Throwable) { problems += "$name: $e at ${e.stackTrace.take(3).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" }}" }
                    try { onUi { canvas.symmetryGuide = null; canvas.visibility = View.VISIBLE; size(oldW, oldH); canvas.benchFailLayerTile(-1) } }
                    catch (e: Stop) { problems += "$name: ${e.message}" }
                    if (canvas.benchErrors.isNotEmpty()) problems += "$name: canvas errors ${canvas.benchErrors.toList().take(3)}"
                    if (refused.isNotEmpty()) notes.put("${name}Said", JSONArray(refused.distinct().take(4)))
                    notes.put("${name}Ms", SystemClock.elapsedRealtime() - at)
                    if (b.id in LAYS_NO_COLOUR) problems.removeAll { it.startsWith("$name:") && ("nothing was painted" in it || "painted 0 tiles left of the line and 0 right" in it) }
                    problems.filter { it.startsWith("$name:") }.forEach { Log.w(TAG, "paintHunt PROBLEM ${b.id} $it") }
                }
                if (problems.isNotEmpty()) failed++
                Log.i(TAG, JSONObject().put("case", "paintHunt").put("brush", b.id).put("sheet", WetSheet.enabled)
                    .put("pass", problems.isEmpty()).put("problems", JSONArray(problems)).put("notes", notes)
                    .put("ms", SystemClock.elapsedRealtime() - t0).toString())
            }
            Log.i(TAG, "paintHunt TOTAL brushes=${brushes.size} failed=$failed")
            file.delete(); java.io.File(file.path + ".bak").delete()
            ui.post { canvas.benchWatch = false; onDone() }
        }, "bench-paint-hunt").start()
    }

    private val cases: List<Pair<String, (BrushPreset) -> Unit>> = listOf(
        "history" to ::history, "midUndo" to ::midUndo, "layers" to ::layers, "pause" to ::paused, "resize" to ::resize,
        "memory" to ::memory, "lift" to ::lift, "mirror" to ::mirror, "tile" to ::tile, "over" to ::over, "erase" to ::erase, "reopen" to ::reopen,
        "open" to ::openShort, "frame" to ::frameShort, "switch" to ::switched)

    // ── the cases ──

    /** Three long strokes across each other without a wait; three presses back, one at a time; three forward; mashed. */
    private fun history(b: BrushPreset) {
        fresh(b)
        val before = picture()
        val d0 = depth()
        for (i in 0..2) stroke(b, i, long = true)
        val after = picture()
        painted("history: three strokes", before, after)
        // Read as it stands from here on: drying a wash is a change of its own, and would clear the redo.
        val back = ArrayList<Map<String, ByteArray>>()
        repeat(3) { undo(); back += still() }
        same("history: three undos", before, back.last())
        if (depth() != d0) problems += "history: three presses left ${depth() - d0} steps"
        repeat(3) { redo() }
        sameOrRan(b, "history: three redos", after, still())
        // The way back after a redo is the same as the first, picture for picture.
        for (i in 0..2) { undo(); sameOrRan(b, "history: undo ${i + 1} again", back[i], still()) }
        repeat(3) { onUi { canvas.redo() } }; repeat(3) { onUi { canvas.undo() } }
        same("history: redo and undo mashed", before, picture())
    }

    /** Undo pressed the moment the pen lifts, and while it is still down; a new stroke after it. */
    private fun midUndo(b: BrushPreset) {
        fresh(b)
        val before = picture()
        stroke(b, 0)
        onUi { canvas.undo() }
        same("midUndo: undo at the lift", before, picture())
        onUi { canvas.redo() }; rest(200)
        painted("midUndo: redo", before, picture())
        undo()
        stroke(b, 1, mid = { canvas.undo() })
        notes.put("midUndoLeftTiles", differ(before, picture()).size)
        // Whether the rest of that pen's stroke painted on or not, what is left is a stroke of its own.
        back(baseDepth)
        same("midUndo: undo with the pen down", before, picture())
        stroke(b, 2)
        painted("midUndo: a stroke after it", before, picture())
    }

    /** Another layer picked with the pen down, and at the lift with a stroke on it at once. */
    private fun layers(b: BrushPreset) {
        fresh(b)
        val one = onUi { canvas.activeLayerId }
        if (!onUi { canvas.addLayer() }) throw Stop("no second layer: ${refused.toList()}")
        fence(); val two = onUi { canvas.activeLayerId }
        base(b)
        onUi { canvas.selectLayer(one) }
        val before = picture()
        stroke(b, 0, mid = { canvas.selectLayer(two) })
        val a = picture()
        painted("layers: a stroke whose layer was left", before, a, one)
        only("layers: a layer picked with the pen down", before, a, one)
        onUi { canvas.selectLayer(one) }
        stroke(b, 1)
        onUi { canvas.selectLayer(two) }
        stroke(b, 2)
        val c = picture()
        painted("layers: the first layer's stroke", a, c, one); painted("layers: the second layer's stroke", a, c, two)
        undo()
        only("layers: undo of the second layer's stroke", a, picture(), one)
        undo()
        same("layers: both undone", a, picture())
        undo()
        same("layers: all undone", before, picture())
    }

    /** The app leaves with the pen down (as the screen does it), and its window goes and comes back. */
    private fun paused(b: BrushPreset) {
        fresh(b)
        val before = picture()
        stroke(b, 0, mid = { canvas.liftInterruptedStroke(); canvas.onPause() })
        rest(1200); onUi { canvas.onResume() }; rest(400)
        val a = picture()
        painted("pause: the stroke under the pen", before, a)
        val d = depth()
        stroke(b, 1, mid = { canvas.liftInterruptedStroke(); canvas.onPause(); canvas.visibility = View.GONE })
        rest(1200); onUi { canvas.visibility = View.VISIBLE; canvas.onResume() }; rest(1200)
        val c = picture()
        painted("pause: the stroke when the window went", a, c)
        presses("pause", 1, back(d))
        same("pause: undo after the window came back", a, picture())
        presses("pause", 1, back(baseDepth))
        same("pause: both undone", before, picture())
        stroke(b, 2)
        painted("pause: a stroke after coming back", before, picture())
    }

    /** The window made small, and turned on its side, with the pen down. */
    private fun resize(b: BrushPreset) {
        fresh(b)
        val before = picture()
        val (oldW, oldH) = onUi { canvas.layoutParams.width to canvas.layoutParams.height }
        stroke(b, 0, mid = { size(w.toInt(), (h / 2).toInt()) })
        rest(500)
        val a = picture()
        painted("resize: a stroke in a window made small", before, a)
        onUi { size(oldW, oldH) }; rest(500)
        same("resize: the window made big again", a, picture())
        val d = depth()
        stroke(b, 1, mid = { size(w.toInt(), (w * 0.6f).toInt()) })
        onUi { size(oldW, oldH) }; rest(500)
        painted("resize: a second stroke", a, picture())
        presses("resize", 1, back(d)); same("resize: one undo", a, picture())
        presses("resize", 1, back(baseDepth)); same("resize: two undos", before, picture())
    }

    /** No graphics memory for a tile of the stroke, early, later and late: whole or not at all, and the next stroke paints. */
    private fun memory(b: BrushPreset) {
        fresh(b)
        val before = picture()
        for (n in listOf(0, 2, 6)) {
            val d = depth()
            onUi { canvas.benchFailLayerTile(n) }
            stroke(b, 0, long = true)
            fence()
            var armed = -1
            val got = CountDownLatch(1)
            onUi { canvas.benchFailLayerTile(-1) { armed = it; got.countDown() } }
            got.await(30, TimeUnit.SECONDS)
            val a = picture()
            val made = if (depth() > d) 1 else 0
            notes.put("memory$n", "${if (armed < 0) "reached" else "not reached"}, ${if (made == 1) "kept" else "refused"}, ${differ(before, a).size} tiles, said ${refused.size}")
            if (made == 0) same("memory: refused at tile $n", before, a)
            if (made == 1) presses("memory", 1, back(d))
            same("memory: undone after the fault at tile $n", before, picture())
        }
        canvas.benchErrors.clear()   // the faults asked for
        stroke(b, 1)
        painted("memory: the next stroke", before, picture())
        undo(); same("memory: the next stroke undone", before, picture())
    }

    /**
     * The same fault in the stroke's LAST piece: the graphics thread is held until the pen is up, so the whole stroke is painted
     * by its end (a flick on a slow phone). One press of Undo, the picture back, words for the artist, and the next stroke paints.
     * Then again after a fault in the middle of a stroke: the atlas is small from there on and the look goes out tile by tile,
     * so part of the stroke is kept and its step must hold all of it.
     */
    private fun lift(b: BrushPreset) {
        fresh(b)
        val before = picture()
        for ((i, n) in listOf(1, 3, 1, 3, 6).withIndex()) {
            if (i == 2) {
                onUi { canvas.benchFailLayerTile(0) }; stroke(b, 0, long = true); fence(); onUi { canvas.benchFailLayerTile(-1) }; fence()
                back(baseDepth); same("lift: undone after the fault in the middle", before, picture())
            }
            val d = depth()
            canvas.benchErrors.clear(); refused.clear()
            onUi { canvas.benchFailLayerTile(n) }; fence()
            val up = CountDownLatch(1)
            onUi { canvas.queueEvent { up.await(30, TimeUnit.SECONDS) } }
            ui.post {
                canvas.preset = b; canvas.colorArgb = COLOURS[0]
                StrokeReplay.play(canvas, path(0, true), null, onDown = {}, onUp = { up.countDown() })
            }
            if (!up.await(60, TimeUnit.SECONDS)) throw Stop("a stroke never ended")
            fence(); rest(300); fence()
            onUi { canvas.benchFailLayerTile(-1) }; fence()
            val errors = canvas.benchErrors.toList()
            val atLift = errors.any { "media end" in it.toString() || "queued command" in it.toString() }
            notes.put("lift$i at $n", "${if (atLift) "failed at the lift" else "NOT at the lift"}, depth +${depth() - d}, said ${refused.toList()}, errors ${errors.take(2)}")
            if (!atLift) { problems += "lift: the fault at tile $n did not come at the lift, so nothing was asked"; continue }
            if (refused.isEmpty()) problems += "lift: the fault at tile $n was not told to the artist"
            if (depth() > d) presses("lift", 1, back(d))
            same("lift: undone after the fault at tile $n", before, picture())
        }
        canvas.benchErrors.clear()   // the faults asked for
        stroke(b, 1)
        painted("lift: the next stroke", before, picture())
        presses("lift: the next stroke", 1, back(baseDepth)); same("lift: the next stroke undone", before, picture())
    }

    /** A mirror and a ring of six: every copy is there, one undo takes them all. */
    private fun mirror(b: BrushPreset) {
        for (n in listOf(2, 6)) {
            fresh(b)
            val before = picture()
            val (cx, cy) = onUi { canvas.view.screenToDoc(w / 2f, h / 2f) }
            val d = depth()
            onUi { canvas.symmetryGuide = Guide.Symmetry(Pt(cx.toDouble(), cy.toDouble()), Pt(cx.toDouble(), cy - 400.0), count = n) }
            play(b, COLOURS[0], StrokeReplay.zigzag(w * .12f, w * .40f, h * .28f, h * .40f, 3, 600.0))
            val a = picture()
            val x = differ(before, a).map { it.substringAfter('/').split('_')[0].toInt() * 256 + 128 }
            val left = x.count { it < cx }; val right = x.count { it > cx }
            notes.put("mirror$n", "$left tiles left, $right right")
            if (left == 0 || right == 0) problems += "mirror: $n copies painted $left tiles left of the line and $right right"
            onUi { canvas.symmetryGuide = null }
            presses("mirror: $n copies", 1, back(d)); same("mirror: $n copies, one undo", before, still())
            redo(); sameOrRan(b, "mirror: $n copies, redo", a, still())
        }
    }

    /** A Tile board switched on: these brushes turn the tiling off and paint. The stroke stays and undoes alone. */
    private fun tile(b: BrushPreset) {
        fresh(b)
        val s = ((w * 0.6f).toInt() / 8) * 8
        val rect = RectPx((w.toInt() - s) / 2, h.toInt() / 5, s, s)
        var n = 0
        onUi { canvas.editBoards { d -> BoardDocumentOps.createImage(d, "Hunt tile", rect, { "hunt-${++n}" }) } }
        val board = state().doc?.boards?.firstOrNull { it.name == "Hunt tile" } ?: throw Stop("no board: ${refused.toList()}")
        val before = picture()
        val armed = CountDownLatch(1); var actual: String? = null
        onUi { canvas.setTileBoard(board.id) { actual = it; armed.countDown() } }
        armed.await(30, TimeUnit.SECONDS)
        if (actual != board.id) throw Stop("the tiling did not switch on")
        val d = depth()
        stroke(b, 0)
        painted("tile: a stroke with tiling on", before, picture())
        presses("tile", 1, back(d)); same("tile: undo", before, picture())
    }

    /** The eraser over plain paint and over this brush's, with editable lines off and on (asked for by name only). */
    private fun erase(b: BrushPreset) {
        val eraser = all.first { it.id == "joybrush.eraser" }
        val linesBefore = canvas.editableLines
        notes.put("eraseLinesBefore", linesBefore)
        try {
            for (p in listOf(all.first { it.id == "joybrush.marker" }, b)) for (lines in listOf(false, true)) {
                onUi { canvas.editableLines = lines }
                fresh(b); stroke(p, 0)
                val a = picture(); val d = depth()
                play(eraser, COLOURS[0], StrokeReplay.zigzag(w * .30f, w * .70f, h * .30f, h * .55f, 4, 700.0))
                val c = picture()
                val (ia, ic) = ink(a) to ink(c)
                val what = "erase: ${p.id}, editable lines ${if (lines) "on" else "off"}"
                notes.put(what, "ink $ia -> $ic, ${depth() - d} steps, ${differ(a, c).size} tiles changed, ${canvas.lineSnapshot.slabTiles} slab tiles, said ${refused.toList().takeLast(2)}")
                if (ic > ia * 0.97) problems += "$what: the eraser took nothing off ($ia -> $ic)"
            }
        } finally { onUi { canvas.editableLines = linesBefore } }
    }

    /** Smudge and eraser across paint the moment the pen lifts. */
    private fun over(b: BrushPreset) {
        val tools = listOf("smudge" to all.firstOrNull { it.id == "joybrush.smudge" }, "eraser" to all.firstOrNull { it.id == "joybrush.eraser" })
        for ((name, t) in tools) {
            if (t == null) { problems += "over: no built-in $name"; continue }
            fresh(b)
            val before = picture()
            stroke(b, 0)
            val a = picture()
            undo(); stroke(b, 0)
            play(t, COLOURS[0], StrokeReplay.zigzag(w * .30f, w * .70f, h * .30f, h * .55f, 4, 700.0))
            val c = picture()
            same("over: $name, left alone", c, picture(after = 1500))
            val (ia, ic) = ink(a) to ink(c)
            notes.put("over_${name}_ink", "$ia -> $ic")
            if (name == "eraser" && ic >= ia) problems += "over: the eraser took nothing off wet paint ($ia -> $ic)"
            val d = depth()
            stroke(b, 1)   // paint over the smudged or rubbed-out place, and take it back
            presses("over: a stroke after the $name", 1, back(d)); same("over: $name, painted over and undone", c, picture())
            presses("over: a stroke and the $name", 2, back(baseDepth))
            same("over: $name, all undone", before, picture())
        }
    }

    /** Six layers, each with this brush and another over it, saved to a file, opened, painted on. */
    private fun reopen(b: BrushPreset) {
        fresh(b)
        val others = OTHERS.mapNotNull { id -> all.firstOrNull { it.id == id } }
        for (i in 0 until 6) {
            if (i > 0) { if (!onUi { canvas.addLayer() }) { notes.put("reopenLayers", i); break }; fence() }
            play(others[i % others.size], COLOURS[i % 3], path(i, false))
            stroke(b, i + 1)
        }
        val shown = picture()
        val saved = contents()
        same("reopen: the save holds what is shown", shown, look(saved))
        JbArchive.save(file, saved)
        val read = JbArchive.open(file)
        same("reopen: the file holds what was saved", look(saved), look(read))
        paintSame("reopen: the file's paint", saved, read)
        val opened = CountDownLatch(1); var why: String? = null
        onUi { canvas.load(read, { why = it; opened.countDown() }) { opened.countDown() } }
        if (!opened.await(120, TimeUnit.SECONDS)) throw Stop("the drawing did not open in two minutes")
        why?.let { throw Stop("open refused: $it") }
        val back = picture(after = 500)
        same("reopen: the opened drawing", shown, back)
        val again = contents()
        paintSame("reopen: the opened drawing's paint", saved, again)
        same("reopen: saving it again", look(saved), look(again))
        notes.put("reopenFileKb", file.length() shr 10).put("reopenTiles", saved.tiles.size).put("reopenPaintTiles", saved.mediaTiles.size)
        stroke(b, 0)
        val a = picture()
        val on = onUi { canvas.activeLayerId }
        painted("reopen: a stroke on it", back, a)
        only("reopen: a stroke on it", back, a, on)
        undo(); same("reopen: undone", back, picture())
    }

    /** Opens [c] on the canvas: null when it opened, else the words it was refused with. Silence is a problem of its own. */
    private fun open(what: String, c: JbContents, seconds: Long = 120): String? {
        val done = CountDownLatch(1); var why: String? = null
        onUi { canvas.load(c, { why = it; done.countDown() }) { done.countDown() } }
        if (!done.await(seconds, TimeUnit.SECONDS)) throw Stop("$what: the drawing neither opened nor was refused in $seconds seconds")
        return why
    }

    /**
     * Graphics memory runs short while a drawing opens. One tile refused: the spare tiles are given back and it opens whole.
     * Every tile refused: it is said in words and the canvas is empty, never part of a drawing; it opens whole afterwards.
     */
    private fun openShort(b: BrushPreset) {
        fresh(b); stroke(b, 0); stroke(b, 1)
        val saved = contents(); val shown = look(saved)
        for (n in listOf(0, 3)) try {
            onUi { canvas.benchFailLayerTile(n) }
            val why = try { open("tile $n refused once", saved, 20) } finally { onUi { canvas.benchFailLayerTile(-1) } }
            if (why != null) problems += "open: one refused tile ($n) ended it: $why"
            same("open: tile $n refused once", shown, picture())
        } catch (e: Stop) { problems += "open: ${e.message}" }
        try {
            onUi { canvas.benchFailLayerTile(2, 100_000) }
            val why = try { open("no memory at all", saved, 20) } finally { onUi { canvas.benchFailLayerTile(-1) } }
            notes.put("openRefused", why ?: "not refused")
            if (why == null) problems += "open: said to be open with no memory for it"
        } catch (e: Stop) { problems += "open: ${e.message}" }
        same("open: no memory at all, so an empty canvas", emptyMap(), picture())
        canvas.benchErrors.clear()   // the faults asked for
        open("afterwards", saved)?.let { problems += "open: afterwards refused: $it" }
        same("open: afterwards", shown, picture())
        val d = depth(); stroke(b, 2); painted("open: a stroke on it", shown, picture())
        presses("open", 1, back(d)); same("open: undone", shown, picture())
    }

    /** The same while a frame with this paint on it is duplicated: one refusal is got over; no memory: words, nothing changed. */
    private fun frameShort(b: BrushPreset) {
        fresh(b)
        val s = ((w * 0.7f).toInt() / 8) * 8
        val rect = RectPx((w.toInt() - s) / 2, h.toInt() / 5, s, s)
        var id = 0
        onUi { canvas.editBoards { d -> BoardDocumentOps.createAnimation(d, "Hunt frames", rect, { "hf-${++id}" }) } }
        fun board() = state().doc?.boards?.firstOrNull { it.name == "Hunt frames" } ?: throw Stop("no board: ${refused.toList()}")
        val which = board().id
        stroke(b, 0)
        fun copy() = onUi { canvas.editBoards { d -> RegionDocumentOps.addFrame(d, which, NewFrame.DUPLICATE, { "hf-${++id}" }) } }
        val before = picture(); val frames = board().frames.size
        // Frames lie over each other, so the page's picture cannot tell a copied one: the copy is read from its own cel.
        val had = contents().tiles.keys.map { it.second }.toSet()
        fun copied(): Pair<Map<String, ByteArray>, Map<String, ByteArray>> {
            val c = contents(); val cels = c.tiles.keys.map { it.second }.toSet() - had
            return c.tiles.filter { (k, t) -> k.second in cels && t.any { it != 0.toByte() } }.entries.associate { (k, t) -> "${k.first}/${k.third}" to t } to
                c.mediaTiles.filter { (k, t) -> k.celId in cels && t.any { it != 0.toByte() } }.entries.associate { (k, t) -> "${k.layerId}/${k.key}.${k.store}" to t }
        }
        val from = depth(); copy(); fence()
        val whole = copied(); back(from)
        if (whole.first.isEmpty()) problems += "frame: a copy with memory to spare holds nothing, so nothing was compared"
        notes.put("frameTiles", whole.first.size).put("framePaintTiles", whole.second.size)
        for (n in listOf(0, 2)) {
            val d = depth(); refused.clear()
            onUi { canvas.benchFailLayerTile(n) }; copy(); fence(); onUi { canvas.benchFailLayerTile(-1) }; fence()
            if (board().frames.size != frames + 1) problems += "frame: one refused tile ($n) and no frame was made (said: ${refused.toList()})"
            else {
                val now = copied()
                same("frame: the copy after a refused tile ($n)", whole.first, now.first)
                val lost = differ(whole.second, now.second)
                if (lost.isNotEmpty()) problems += "frame: the copy's paint after a refused tile ($n): ${lost.size} of ${whole.second.size} differ"
                presses("frame", 1, back(d))
            }
            same("frame: undone after tile $n", before, picture())
        }
        val d = depth(); refused.clear()
        onUi { canvas.benchFailLayerTile(1, 100_000) }; copy(); fence(); onUi { canvas.benchFailLayerTile(-1) }; fence()
        if (board().frames.size != frames) problems += "frame: a frame was made with no memory for it"
        if (refused.isEmpty()) problems += "frame: no memory, and nothing was said"
        refused.filter { "stroke" in it || "GL error" in it || "bench" in it }.forEach { problems += "frame: not words for an artist: $it" }
        if (depth() != d) problems += "frame: a refused frame left ${depth() - d} steps"
        same("frame: refused", before, picture())
        canvas.benchErrors.clear()   // the faults asked for
        refused.clear(); copy(); fence()
        if (board().frames.size != frames + 1) problems += "frame: no frame afterwards (said: ${refused.toList()})"
    }

    /** Another drawing opens with the pen down on wet paint: the new drawing is exactly itself, and is painted on as usual. */
    private fun switched(b: BrushPreset) {
        fresh(b); stroke(b, 2)
        val saved = contents(); val shown = look(saved)
        for (i in 0..1) {
            fresh(b)
            val done = CountDownLatch(1); var why: String? = null
            stroke(b, i, long = true, mid = { canvas.load(saved, { why = it; done.countDown() }) { done.countDown() } })
            if (!done.await(60, TimeUnit.SECONDS)) throw Stop("the drawing did not open under the pen")
            why?.let { throw Stop("open refused: $it") }
            val now = picture(after = 500)
            notes.put("switch$i", "depth ${depth()}, ${differ(shown, now).size} tiles other")
            // What that pen still paints may be a stroke of its own on the new drawing, but Undo then takes it back.
            back(0); same("switch: the drawing opened under the pen", shown, picture())
        }
        val d = depth(); stroke(b, 1); painted("switch: a stroke on it", shown, picture())
        presses("switch", 1, back(d)); same("switch: undone", shown, picture())
    }

    // ── what a person does ──

    private var baseDepth = 0

    /** A new drawing with dry paint of the brush's own kind on it, for the brushes that only move paint. */
    private fun fresh(b: BrushPreset) {
        val made = CountDownLatch(1)
        onUi { canvas.symmetryGuide = null; canvas.benchFreshDrawing { made.countDown() } }
        if (!made.await(60, TimeUnit.SECONDS)) throw Stop("no fresh drawing in a minute")
        base(b)
        if (picture().isEmpty()) throw Stop("the ground stroke painted nothing, so nothing here can be asked (said: ${refused.toList().takeLast(2)})")
        baseDepth = depth()
    }

    private fun base(b: BrushPreset) {
        val under = when (b.media?.medium) { MEDIUM_WET -> "media:wet:Wash"; MEDIUM_PASTE -> "media:paste:Oil round"; else -> "media:dry:2B" }
        play(all.firstOrNull { it.id == under } ?: b, 0xFFE8C21E.toInt(), StrokeReplay.zigzag(w * .15f, w * .85f, h * .25f, h * .60f, 6, 900.0))
        dry()
    }

    private fun size(wide: Int, high: Int) { canvas.layoutParams = canvas.layoutParams.apply { width = wide; height = high } }

    private fun path(i: Int, long: Boolean): List<StrokeReplay.Sample> {
        val ms = if (long) 1600.0 else 600.0
        return when (i % 3) {
            0 -> StrokeReplay.zigzag(w * .18f, w * .82f, h * .30f, h * .52f, if (long) 7 else 3, ms)
            1 -> StrokeReplay.zigzag(w * .80f, w * .25f, h * .56f, h * .26f, if (long) 6 else 2, ms)
            else -> StrokeReplay.zigzag(w * .30f, w * .75f, h * .22f, h * .62f, if (long) 5 else 2, ms)
        }
    }

    private fun stroke(b: BrushPreset, i: Int, long: Boolean = false, mid: (() -> Unit)? = null) = play(b, COLOURS[i % 3], path(i, long), mid)

    private fun play(b: BrushPreset, colour: Int, samples: List<StrokeReplay.Sample>, mid: (() -> Unit)? = null) {
        val up = CountDownLatch(1)
        ui.post {
            canvas.preset = b; canvas.colorArgb = colour
            if (mid != null) ui.postDelayed(mid, 50L + (samples.last().tMs * 0.55).toLong())
            StrokeReplay.play(canvas, samples, null, onDown = {}, onUp = { up.countDown() })
        }
        if (!up.await(60, TimeUnit.SECONDS)) throw Stop("a stroke never ended")
    }

    private fun undo() { onUi { canvas.undo() }; fence() }
    /** Presses Undo until the history is back at [to]; how many it took. */
    private fun back(to: Int): Int { var n = 0; while (depth() > to) { undo(); if (++n > 12) throw Stop("a dozen presses of Undo did not get back") }; return n }
    private fun presses(what: String, want: Int, took: Int) { if (took != want) problems += "$what: $took presses of Undo took back $want strokes" }
    private fun redo() { onUi { canvas.redo() }; fence() }

    // ── what is on the page ──

    private fun state(): JbCanvasView.BenchState {
        val got = CountDownLatch(1); var st: JbCanvasView.BenchState? = null; var why: String? = null
        onUi { canvas.benchState(readPixels = false) { s, e -> st = s; why = e; got.countDown() } }
        if (!got.await(120, TimeUnit.SECONDS)) throw Stop("the canvas did not answer in two minutes")
        return st ?: throw Stop("the canvas could not be read: $why")
    }
    private fun fence() { state() }
    private fun depth() = state().undoDepth

    /** Dries a wash where it lies and waits until nothing runs. */
    private fun dry() {
        fence(); onUi { canvas.benchDryWash() }
        val t0 = SystemClock.elapsedRealtime(); var calm = 0
        while (calm < 2) {
            if (state().idle) calm++ else calm = 0
            if (SystemClock.elapsedRealtime() - t0 > 90_000) throw Stop("still busy after a minute and a half")
            rest(60)
        }
    }

    private fun picture(after: Long = 0): Map<String, ByteArray> { if (after > 0) rest(after); dry(); return look(read { ok, bad -> canvas.snapshotPicture(ok, bad) }) }
    /** The page as it stands, a wash left wet. */
    private fun still(): Map<String, ByteArray> { fence(); rest(150); return look(read { ok, bad -> canvas.snapshotPicture(ok, bad, keepWet = true) }) }
    private fun contents(): JbContents { dry(); return read { ok, bad -> canvas.snapshot(ok, bad) } }

    private fun read(ask: ((JbContents) -> Unit, (String) -> Unit) -> Unit): JbContents {
        val got = CountDownLatch(1); var c: JbContents? = null; var why: String? = null
        onUi { ask({ c = it; got.countDown() }, { why = it; got.countDown() }) }
        if (!got.await(120, TimeUnit.SECONDS)) throw Stop("the drawing was not read in two minutes")
        return c ?: throw Stop("the drawing could not be read: $why")
    }

    /** Tiles that show anything, "layer/tx_ty". Where editable lines (eraser marks too) cross a tile, [JbContents.tiles] is only what
     *  lies under them; [JbContents.looks] is the tile as the screen shows it. */
    private fun look(c: JbContents): Map<String, ByteArray> =
        (c.tiles + c.looks).entries.filter { (_, t) -> t.any { it != 0.toByte() } }.associate { (k, t) -> "${k.first}/${k.third}" to t }

    private fun differ(a: Map<String, ByteArray>, b: Map<String, ByteArray>) =
        (a.keys + b.keys).filter { k -> val x = a[k]; val y = b[k]; x == null || y == null || !x.contentEquals(y) }.sorted()

    /** How far apart: pixels that differ and the most one channel is off. */
    private fun howFar(a: Map<String, ByteArray>, b: Map<String, ByteArray>, keys: List<String>): String {
        var px = 0; var most = 0; val none = ByteArray(256 * 256 * 4)
        for (k in keys) {
            val x = a[k] ?: none; val y = b[k] ?: none
            var i = 0
            while (i < x.size) {
                var d = 0
                for (c in 0..3) d = maxOf(d, kotlin.math.abs((x[i + c].toInt() and 255) - (y[i + c].toInt() and 255)))
                if (d > 0) { px++; most = maxOf(most, d) }
                i += 4
            }
        }
        return "${keys.size} tiles, $px px, by up to $most: ${keys.take(5)}"
    }

    private fun ink(p: Map<String, ByteArray>): Long = p.values.sumOf { t -> var s = 0L; var i = 3; while (i < t.size) { s += t[i].toInt() and 255; i += 4 }; s }

    private fun same(what: String, want: Map<String, ByteArray>, got: Map<String, ByteArray>) {
        val d = differ(want, got)
        if (d.isNotEmpty()) problems += "$what: ${howFar(want, got, d)}"
    }

    /** Watercolour goes on running after a redo, so its picture may move; it may not lose the paint. */
    private fun sameOrRan(b: BrushPreset, what: String, want: Map<String, ByteArray>, got: Map<String, ByteArray>) {
        if (b.media?.medium != MEDIUM_WET) { same(what, want, got); return }
        val d = differ(want, got)
        if (d.isEmpty()) return
        val (x, y) = ink(want) to ink(got)
        notes.put(what, "ran on: ${howFar(want, got, d)}; ink $x -> $y")
        if (y < x * 0.9 || y > x * 1.1) problems += "$what: the wash is not the same amount of paint ($x -> $y)"
    }

    private fun painted(what: String, before: Map<String, ByteArray>, after: Map<String, ByteArray>, layer: String? = null) {
        val d = differ(before, after).filter { layer == null || it.startsWith("$layer/") }
        if (d.isEmpty()) problems += "$what: nothing was painted (said: ${refused.toList().takeLast(2)})"
    }

    private fun only(what: String, before: Map<String, ByteArray>, after: Map<String, ByteArray>, layer: String) {
        val d = differ(before, after).filterNot { it.startsWith("$layer/") }
        if (d.isNotEmpty()) problems += "$what: another layer changed: ${howFar(before, after, d)}"
    }

    private fun paintSame(what: String, a: JbContents, b: JbContents) {
        fun held(c: JbContents) = c.mediaTiles.filterValues { t -> t.any { it != 0.toByte() } }
        val (x, y) = held(a) to held(b)
        val d = (x.keys + y.keys).filter { k -> x[k] == null || y[k] == null || !x.getValue(k).contentEquals(y.getValue(k)) }
        if (d.isNotEmpty()) problems += "$what: ${d.size} of ${x.size} paint tiles differ: " +
            "${d.take(4).map { "${it.layerId}/${it.key}.${it.store}${if (x[it] == null) " new" else if (y[it] == null) " gone" else ""}" }}"
    }

    // ── threads ──

    private fun rest(ms: Long) = Thread.sleep(ms)

    private fun <T> onUi(block: () -> T): T {
        val done = CountDownLatch(1); var out: Result<T>? = null
        ui.post { out = runCatching(block); done.countDown() }
        if (!done.await(60, TimeUnit.SECONDS)) throw Stop("the screen was stuck for a minute")
        return out!!.getOrThrow()
    }

    private companion object {
        const val TAG = BenchRunner.TAG
        val COLOURS = listOf(0xFF2F7D3A.toInt(), 0xFFB8461A.toInt(), 0xFF2040E0.toInt())
        val OTHERS = listOf("media:dry:2B", "media:paste:Oil round", "media:wet:Wash", "media:paste:Palette knife 1", "media:wet:Round", "media:dry:HB")
    }
}
