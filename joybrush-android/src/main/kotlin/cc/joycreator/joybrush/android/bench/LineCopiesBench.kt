package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.android.select.LineSelectionClipboard
import cc.joycreator.joybrush.android.select.PaintClipboard
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.UnibrushModes
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.RectPx
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.sin

/**
 * `jb_bench lineCopies` (12-24): the eight faults of the second selection hunt, played on the real engine and held on the
 * screen for a photograph (`copiesShot <name>`), with what can be read checked too: lines copied out of a clipped layer and
 * a frame, a picture brush's lines carried to another drawing and an ordinary brush's to one that holds a picture brush, a
 * flat nib turned right round and flipped there and back, words pasted in a second drawing, and the layers nobody sees
 * (clipped to a hidden one, and hidden). Never saves over anything.
 */
class LineCopiesBench(private val canvas: JbCanvasView, private val screen: WordsBench.Screen, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val refusedBefore = canvas.onRefused
    private val noticeBefore = canvas.onNotice
    private val editableBefore = canvas.editableLines
    private val pngsBefore = canvas.brushPngs
    private val linesBefore = LineSelectionClipboard.preserveForBench()
    private var active = true
    private var failed = 0
    private var problems = ArrayList<String>()
    private val heard = ArrayList<String>()
    private val select get() = screen.select!!
    private val tool get() = select.tool

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() {
        active = false; ui.removeCallbacksAndMessages(null)
        canvas.onRefused = refusedBefore; canvas.onNotice = noticeBefore; canvas.editableLines = editableBefore; canvas.brushPngs = pngsBefore; linesBefore()
    }

    fun start() {
        if (screen.select == null) { Log.i(BenchRunner.TAG, "copies TOTAL failed=no Select tool"); cleanup(); finished(); return }
        canvas.brushPngs = cc.joycreator.joybrush.androidkit.UnibrushResources()::pngs   // the picture brush's own pictures
        canvas.onRefused = { heard += it; refusedBefore?.invoke(it) }
        canvas.onNotice = { heard += it; noticeBefore?.invoke(it) }
        val steps = ArrayDeque<Pair<String, (() -> Unit) -> Unit>>(listOf(
            "from a clipped layer" to ::fromClipped, "from a frame" to ::fromFrame,
            "picture brush to another drawing" to { n -> between(picture, null, n) }, "ordinary brush beside a picture brush" to { n -> between(nib, picture, n) },
            "nib turned right round" to ::turned, "words in another drawing" to ::words,
            "clipped to a hidden layer" to ::clippedToHidden, "pasted on a hidden layer" to ::onHidden,
            "half out of its frame" to { n -> outOfFrame(.08f, 2, n) }, "right out of its frame" to { n -> outOfFrame(.4f, 1, n) },
            "a photo put down" to ::photoDown, "a new board waiting" to ::boardWaiting))
        fun next() {
            if (!active) return
            val (name, run) = steps.removeFirstOrNull() ?: run {
                Log.i(BenchRunner.TAG, "copies TOTAL failed=$failed"); Log.i(BenchRunner.TAG, "done"); cleanup(); finished(); return
            }
            problems = ArrayList(); heard.clear(); select.lastNote = null
            fresh { run {
                if (problems.isNotEmpty()) failed++
                Log.i(BenchRunner.TAG, JSONObject().put("copies", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).put("said", said()).toString())
                shot(name) { next() }
            } }
        }
        next()
    }

    private fun check(ok: Boolean, words: () -> String) { if (!ok) problems.add(words()) }
    private fun later(then: () -> Unit) = later(900, then)
    private fun later(ms: Long, then: () -> Unit) { ui.postDelayed({ if (active) try { then() } catch (e: Exception) {
        Log.w(BenchRunner.TAG, e); Log.i(BenchRunner.TAG, "copies TOTAL failed=stopped by $e"); cleanup(); finished() } }, ms) }
    private fun once(ready: () -> Boolean, left: Int = 80, then: () -> Unit) { later(200) { if (ready() || left == 0) later(then) else once(ready, left - 1, then) } }
    /** The screen as it is, held long enough for a photograph on a slow emulator. */
    private fun shot(name: String, then: () -> Unit) = page { later(1500) { Log.i(BenchRunner.TAG, "copiesShot ${name.replace(' ', '_')}"); later(6000, then) } }
    private fun said() = (heard + listOfNotNull(select.lastNote)).joinToString(" | ")

    private val nib: BrushPreset get() = ink(44f).let { it.copy(tip = it.tip.copy(aspect = .8f, angle = Param(35f), followDirection = false)) }
    private val picture: BrushPreset get() = UnibrushModes.presets().first { it.id == "unibrush.texture" }.copy(size = Param(60f))
    private fun ink(size: Float) = BrushLibrary.builtIn().first { it.id == "joybrush.ink" }.copy(size = Param(size))

    private fun fresh(then: () -> Unit) = once({ canvas.pageWidth > 100 && canvas.pageHeight > 100 }) { canvas.benchFreshDrawing { later { tool.end(); canvas.editableLines = true; then() } } }
    private fun count() = canvas.lineSnapshot.planes.values.sumOf { it.size }
    private fun line(y: Float, argb: Int, brush: BrushPreset, from: Float = .2f, to: Float = .8f, then: () -> Unit) {
        canvas.preset = brush; canvas.colorArgb = argb
        val w = canvas.pageWidth; val h = canvas.pageHeight; val had = count()
        check(canvas.drawStrokeAsPen(List(60) { i -> (from + (to - from) * i / 59f) * w to (y + .05f * sin(i / 6f)) * h })) { "the stroke did not start" }
        once({ count() > had }) { check(count() > had) { "the stroke was not kept as a line: ${canvas.lastLineRefusal}" }; then() }
    }
    private fun layer(then: (String) -> Unit) { check(canvas.addLayer()) { "no new layer" }; page { later { then(canvas.activeLayerId) } } }
    /** A new layer and a paste in the same breath, as a quick hand does it: the drawing's own record of the layer is not there yet. */
    private fun pasteOnNewLayer(more: Int, then: () -> Unit) { check(canvas.addLayer()) { "no new layer" }; paste(more, then) }
    /** Every line of the active layer copied. */
    private fun copy(then: () -> Unit) {
        LineSelectionClipboard.clearForTests()
        check(tool.selectAllLines()) { "nothing to copy: ${said()}" }
        later { select.copyForBench(); once({ LineSelectionClipboard.hasLines }) { check(LineSelectionClipboard.hasLines) { "not copied: ${said()}" }; then() } }
    }
    private fun paste(more: Int, then: () -> Unit) {
        val had = count(); select.pasteCopiedLines()
        once({ count() >= had + more }) { check(count() == had + more) { "${count() - had} lines pasted, not $more: ${said()}" }; then() }
    }
    private fun page(then: (BenchPage) -> Unit) = canvas.benchState { s, why -> if (active) { if (s == null) problems.add("no page: $why")
        later(0) { then(BenchPage(s?.planes?.get("visible").orEmpty(), s?.undoDepth ?: -1)) } } }

    private fun fromClipped(next: () -> Unit) = line(.3f, RED, ink(80f)) { layer { id -> canvas.setClip(id, true); line(.32f, BLUE, nib) { copy {
        pasteOnNewLayer(1) { down(.3f) { next() } } } } } }

    private fun fromFrame(next: () -> Unit) {
        var n = 0
        canvas.editBoards { d -> BoardDocumentOps.createAnimation(d, "Clip", RectPx(canvas.pageWidth / 8, canvas.pageHeight / 5, canvas.pageWidth * 3 / 4, canvas.pageHeight / 4)) { "lc-${++n}" } }
        later { line(.32f, BLUE, nib) { copy { pasteOnNewLayer(1) { down(.06f) { next() } } } } }
    }

    /** FRM-out: a frame's line let go over the board's edge or right outside it: all of it is seen, and one Undo takes it back. */
    private fun outOfFrame(by: Float, sides: Int, next: () -> Unit) {
        var n = 0
        canvas.editBoards { d -> BoardDocumentOps.createAnimation(d, "Clip", RectPx(canvas.pageWidth / 8, canvas.pageHeight / 5, canvas.pageWidth * 3 / 4, canvas.pageHeight / 4)) { "of-${++n}" } }
        later { line(.35f, BLUE, nib) { tool.selectAllLines(); page { was -> down(by) { page { p ->
            check(count() == sides) { "${count()} lines, not $sides: ${said()}" }
            check(abs(p.ink() - was.ink()) <= was.ink() / 50) { "${p.ink() * 100 / maxOf(1, was.ink())} of 100 parts of the line are seen" }
            check(p.undo == was.undo + 1) { "${p.undo - was.undo} steps" }
            check(tool.selection != null) { "nothing in the hand" }
            canvas.undo(); later(1800) { page { back ->
                check(back.worst(was) <= 1) { "Undo left another picture (off by ${back.worst(was)})" }
                canvas.redo(); later(1800, next)
            } }
        } } } } }
    }
    private fun BenchPage.ink(): Long = tiles.values.sumOf { t -> var s = 0L; for (i in 3 until t.size step 4) s += t[i].toInt() and 255; s }

    /** JB-sel2: a photo is put down with the tick, then the pen paints: the brush is back in the hand. */
    private fun photoDown(next: () -> Unit) {
        val bring = SelectPaintBench.bringIn ?: run { problems.add("no way to bring one in"); next(); return }
        select.selectToolInHand = false
        bring(listOf(android.graphics.Bitmap.createBitmap(800, 600, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(GREEN) }))
        once({ tool.selection != null }) {
            check(tool.selection != null && tool.selectToolInHand) { "the photo is not in the hand" }
            shot("a photo in the hand") {
                tool.end()   // what the tick does
                later { check(!tool.selectToolInHand) { "Select is still in the hand" }; next() }
            }
        }
    }

    private fun boardWaiting(next: () -> Unit) { screen.startBoard(); later(next) }

    /** What is in the hand carried down the page by [by] of its height, so the picture shows both. */
    private fun down(by: Float, then: () -> Unit) {
        val q = tool.boxDoc?.copyOf() ?: run { problems.add("nothing in the hand"); then(); return }
        for (i in 0 until 4) q[i * 2 + 1] += Math.round(by * canvas.pageHeight).toFloat()
        tool.beginBox(); check(tool.boxTo(q) && tool.commitBox()) { "it would not move: ${said()}" }; later(then)
    }

    /** Two lines of [brush] copied to another drawing, one that already holds a line of [there] when given. */
    private fun between(brush: BrushPreset, there: BrushPreset?, next: () -> Unit) = line(.35f, RED, brush) { line(.45f, BLUE, brush) { copy { page { was ->
        canvas.benchFreshDrawing { later { tool.end(); canvas.editableLines = true
            val go = { paste(2) { if (there == null) page { p -> check(p.worst(was) <= 1) { "not the same picture there (off by ${p.worst(was)})" }; next() } else next() } }
            if (there == null) go() else line(.65f, GREEN, there) { layer { go() } }
        } }
    } } } }

    private fun turned(next: () -> Unit) = line(.4f, RED, nib) { page { drawn ->
        tool.selectAllLines()
        later { repeat(4) { quarter() }; tool.flip(true); tool.flip(true); tool.flip(false); tool.flip(false)
            later { page { p -> // a soft edge may shift by a few hundredths of a pixel
                check(p.worst(drawn) <= 12) { "turned right round it is another line (off by ${p.worst(drawn)})" }
                // a copy half turned beside it: the same thick and thin strokes, seen from the other side
                quarter(); quarter(); down(.25f) { next() } } } }
    } }
    private fun quarter() {
        val q = tool.boxDoc?.copyOf() ?: run { problems.add("no box"); return }
        val cx = (q[0] + q[4]) / 2; val cy = (q[1] + q[5]) / 2
        for (i in 0 until 4) { val x = q[i * 2]; val y = q[i * 2 + 1]; q[i * 2] = cx - (y - cy); q[i * 2 + 1] = cy + (x - cx) }
        tool.beginBox(); check(tool.boxTo(q) && tool.commitBox()) { "no quarter turn" }
    }

    private fun words(next: () -> Unit) {
        val made = screen.text.drawn("Hello", cc.joycreator.joybrush.android.text.PlainLetters.families.first().key, 0xFF101010.toInt(), 120.0, null) ?: run { problems.add("no words"); next(); return }
        screen.text.placeNew(made.first, made.second, 120.0, true) { put -> put {}; later { tool.boxDoc ?: run { problems.add("the words are not in the hand"); next(); return@later }
            down(.2f) { page { was -> PaintClipboard.clearForTest(); select.copyForBench(); once({ PaintClipboard.clip != null }) {
                canvas.benchFreshDrawing { later { select.pastePaint(); once({ tool.selection != null }) { page { p ->
                    val a = was.box; val b = p.box
                    check(a != null && b != null && (0..3).all { abs(a[it] - b[it]) <= 1 }) { "the words are at ${b?.toList()}, not at ${a?.toList()}" }
                    next()
                } } } }
            } } } } }
    }

    /** A green line under, red on a layer that gets hidden, blue clipped to it: nobody sees the blue, so no loop takes it. */
    private fun clippedToHidden(next: () -> Unit) = line(.6f, GREEN, nib) { copy { layer { base -> line(.35f, RED, ink(90f)) { layer { clip ->
        canvas.setClip(clip, true)
        line(.36f, BLUE, nib) { canvas.setLayerVisible(base, false); later {
            select.lastNote = null
            check(!tool.selectAllLines()) { "a line nobody sees was picked" }
            shot("clipped to a hidden layer before") {
                val had = count(); select.pasteCopiedLines()
                later(2500) {
                    check(count() == had && said().contains("is hidden")) { "${count() - had} lines went in unseen, said: ${said()}" }
                    next()
                }
            }
        } }
    } } } } }

    private fun onHidden(next: () -> Unit) = line(.35f, RED, nib) { copy { layer { id -> canvas.setLayerVisible(id, false); later {
        val had = count(); select.lastNote = null; heard.clear()
        select.pasteCopiedLines()
        later(2500) {
            val shown = canvas.layers[id]?.visible == true
            Log.i(BenchRunner.TAG, "copies hidden layer: shown=$shown added=${count() - had} said=${said()}")
            check(said().isNotEmpty()) { "nothing was said" }
            check(shown || count() == had) { "lines went in unseen" }
            next()
        }
    } } } }

    private fun BenchPage.worst(o: BenchPage): Int {
        var most = 0
        for (k in tiles.keys + o.tiles.keys) { val a = tiles[k]; val b = o.tiles[k]
            for (i in 0 until (a ?: b)!!.size) most = maxOf(most, abs(((a?.get(i) ?: 0).toInt() and 255) - ((b?.get(i) ?: 0).toInt() and 255))) }
        return most
    }

    private companion object { const val RED = 0xFFB03020.toInt(); const val BLUE = 0xFF2050C0.toInt(); const val GREEN = 0xFF208040.toInt() }
}
