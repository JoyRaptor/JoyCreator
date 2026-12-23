package cc.joycreator.joybrush.android.bench

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.android.select.LineSelectionClipboard
import cc.joycreator.joybrush.android.select.PaintClipboard
import cc.joycreator.joybrush.android.select.SelectController
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.select.SelectionLine
import cc.joycreator.joybrush.core.select.SelectionState
import cc.joycreator.joybrush.core.shape.Pt
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.sin

/**
 * `jb_bench moves` (12-23): work moved between places on the real engine, each on a fresh drawing that is never saved.
 * Cut, copied and pasted between layers, onto hidden, locked, masked and clipped ones, half off the page, huge, into
 * another drawing and for another app; Undo after changing layers. Pixels are compared exactly. One JSON line each on
 * [BenchRunner.TAG]; `movesShot` lines hold the screen for a photograph. The words said are read from [SelectController.lastNote].
 */
class MovePlacesBench(private val canvas: JbCanvasView, private val screen: WordsBench.Screen, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val refusedBefore = canvas.onRefused
    private val noticeBefore = canvas.onNotice
    private val editableBefore = canvas.editableLines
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
        canvas.onRefused = refusedBefore; canvas.onNotice = noticeBefore; canvas.editableLines = editableBefore
        linesBefore()
    }

    fun start() {
        if (screen.select == null) { Log.i(BenchRunner.TAG, "moves TOTAL failed=no Select tool"); cleanup(); finished(); return }
        canvas.onRefused = { heard += it; refusedBefore?.invoke(it) }
        canvas.onNotice = { heard += it; noticeBefore?.invoke(it) }
        val steps = ArrayDeque<Pair<String, (() -> Unit) -> Unit>>()
        steps += "undo a cut" to { n -> undone(false, false, n) }
        steps += "undo a cut and a layer" to { n -> undone(true, false, n) }
        steps += "undo a cut a layer and a paste" to { n -> undone(true, true, n) }
        steps += "cut to another layer" to ::betweenLayers
        steps += "copies on one layer" to ::copies
        steps += "hidden layer" to ::hidden
        steps += "locked layer" to ::locked
        steps += "masked layer" to ::masked
        steps += "clipped layer" to ::clipped
        steps += "half off the page" to ::offPage
        steps += "huge" to ::huge
        steps += "another drawing" to ::otherDrawing
        steps += "lines to another layer" to ::lines
        steps += "lines and paint in one loop" to ::mixed
        fun next() {
            if (!active) return
            val (name, run) = steps.removeFirstOrNull() ?: run {
                Log.i(BenchRunner.TAG, "moves TOTAL failed=$failed"); Log.i(BenchRunner.TAG, "done"); cleanup(); finished(); return
            }
            problems = ArrayList(); heard.clear()
            var said = false
            finishStep = {
                if (!said) {
                    said = true
                    if (problems.isNotEmpty()) failed++
                    Log.i(BenchRunner.TAG, JSONObject().put("moves", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).toString())
                    Log.i(BenchRunner.TAG, "movesShot ${name.replace(' ', '_')}")
                    later(6000) { next() }   // long enough for the photograph on a slow emulator
                }
            }
            try { run { finishStep() } } catch (e: Exception) { problems.add(e.toString()); finishStep() }
        }
        next()
    }

    private var finishStep: () -> Unit = {}

    private fun check(ok: Boolean, words: () -> String) { if (!ok) problems.add(words()) }
    private fun later(ms: Long = 900, then: () -> Unit) {
        ui.postDelayed({ if (active) try { then() } catch (e: Exception) { Log.w(BenchRunner.TAG, e); problems.add(e.toString()); finishStep() } }, ms)
    }
    private fun once(ready: () -> Boolean, left: Int = 50, then: () -> Unit) {
        later(200) { if (ready() || left == 0) later(500, then) else once(ready, left - 1, then) }
    }

    private fun page(then: (BenchPage) -> Unit) { val t0 = android.os.SystemClock.uptimeMillis(); canvas.benchState { s, why ->
        Log.i(BenchRunner.TAG, "moves page read in ${android.os.SystemClock.uptimeMillis() - t0} ms")
        if (active) { if (s == null) problems.add("could not read the page: $why"); later(0) { then(BenchPage(s?.planes?.get("visible").orEmpty(), s?.undoDepth ?: -1)) } }
    } }
    private fun page(layer: String, then: (BenchPage) -> Unit) { if (canvas.activeLayerId != layer) canvas.selectLayer(layer); later(400) { page(then) } }

    /** A fresh drawing with a wavy stroke of paint (soft edges, two colours) in the middle of the first layer. */
    private fun fresh(w: Int = 0, h: Int = 0, across: Float = .3f, then: (first: String, paint: BenchPage) -> Unit) {
        val go = {
            later(700) {
                brush(28f); canvas.editableLines = false
                stroke(.5f - across / 2, .42f, .5f + across / 2, 0xFFB03020.toInt())
                later { stroke(.5f - across / 2, .46f, .5f + across / 2, 0x802050C0.toInt()); later(1200) {
                    val id = canvas.activeLayerId
                    page { p -> check(p.box != null && p.box[2] - p.box[0] > 100) { "the strokes were not painted: ${p.box?.toList()} on a page of ${canvas.pageWidth} x ${canvas.pageHeight}" }; heard.clear(); then(id, p) }
                } }
            }
        }
        // A drawing "the size of the screen" asked for before the screen has a size is one dot, for good: the canvas's own
        // first page says when the size is known.
        once({ canvas.pageWidth > 100 && canvas.pageHeight > 100 }) {
            if (w > 0) canvas.benchFreshDrawing(w, h) { go() } else canvas.benchFreshDrawing { go() }
        }
    }
    private fun brush(size: Float) {
        canvas.preset = BrushLibrary.builtIn().first { it.id == "joybrush.ink" }.let { it.copy(size = Param(size)) }
    }
    private fun stroke(x0: Float, y: Float, x1: Float, argb: Int) {
        canvas.colorArgb = argb
        val w = canvas.pageWidth; val h = canvas.pageHeight
        check(canvas.drawStrokeAsPen(List(40) { i -> (x0 + (x1 - x0) * i / 39f) * w to (y + .02f * sin(i / 3f)) * h })) { "the stroke did not start" }
    }

    /** The box round [p]'s paint, with room, as a paint selection; then Copy or Cut. */
    private fun take(p: BenchPage, cut: Boolean, then: () -> Unit) {
        val b = p.box ?: run { problems.add("nothing to select"); finishStep(); return }
        PaintClipboard.clearForTest()
        val t0 = android.os.SystemClock.uptimeMillis()
        check(tool.selectAllPaint(b[0] - 9.0, b[1] - 9.0, b[2] + 10.0, b[3] + 10.0)) { "the paint could not be selected" }
        Log.i(BenchRunner.TAG, "moves selected in ${android.os.SystemClock.uptimeMillis() - t0} ms")
        later { select.lastNote = null; select.copyForBench(cut); once({ PaintClipboard.clip != null || select.lastNote != null }) { later(600, then) } }
    }
    /** Paste, then wait until it is down (the paste is the selection) or something was said instead; the time it took is logged. */
    private fun paste(then: () -> Unit) {
        val was = tool.selection; val said = heard.size; val note = select.lastNote
        val t0 = android.os.SystemClock.uptimeMillis()
        select.lastNote = null
        select.pastePaint()
        fun wait(left: Int) {
            val down = tool.selection != null && tool.selection !== was
            if (down || heard.size > said || select.lastNote != null || left == 0) {
                Log.i(BenchRunner.TAG, "moves paste after ${android.os.SystemClock.uptimeMillis() - t0} ms, down=$down")
                if (select.lastNote == null) select.lastNote = note
                later(900, then)
            } else later(50) { wait(left - 1) }
        }
        // software graphics can be a long time over one frame: this waits for the paste, the time is in the log
        wait(3600)   // a wide brush on a tablet drawn in software took over a minute
    }
    private fun said() = (heard + listOfNotNull(select.lastNote)).joinToString(" | ")
    private fun newLayer(): String { check(canvas.addLayer()) { "no new layer" }; return canvas.activeLayerId }

    private fun betweenLayers(next: () -> Unit) = fresh { first, was ->
        take(was, cut = true) {
            page { gone ->
                check(gone.box == null) { "cut left paint behind: ${gone.box?.toList()}" }
                check(gone.undo == was.undo + 1) { "a cut took ${gone.undo - was.undo} steps" }
                val second = newLayer()
                later { paste { page { there ->
                    check(there.same(was)) { "pasted on another layer it is not where, or not what, it was: ${was.box?.toList()} to ${there.box?.toList()}" }
                    // Undo with the first layer back in the hand: the paste goes, then the layer, then the cut comes back
                    page(first) {
                        canvas.undo()
                        page(second) { empty ->
                            check(empty.box == null) { "Undo with another layer in the hand did not take the paste away" }
                            canvas.undo()
                            later { check(canvas.layers[second] == null) { "the second Undo did not take the layer away" }
                                canvas.undo()
                                page(first) { back -> check(back.same(was)) { "the third Undo did not bring the cut paint back exactly" }
                                    onScreen(was, "after the third Undo") { next() } }
                            }
                        }
                    }
                } } }
            }
        }
    }

    /** Cut, perhaps a new layer, perhaps a paste on it, then every step undone: the paint is back, and it is on the SCREEN. */
    private fun undone(layer: Boolean, paste: Boolean, next: () -> Unit) = fresh { first, was -> onScreen(was, "before") {
        take(was, cut = true) {
            val steps = 1 + (if (layer) 1 else 0) + (if (paste) 1 else 0)
            if (layer) newLayer()
            fun back() { repeat(steps) { canvas.undo() }
                later { page(first) { p ->
                    check(p.same(was)) { "Undo did not bring the paint back" }
                    onScreen(was, "after Undo") { next() }
                } }
            }
            later { if (paste) paste { back() } else back() }
        }
    } }

    /** Is [p]'s paint really shown? The canvas's own surface is copied and the colours looked for where the paint is. */
    private fun onScreen(p: BenchPage, at: String, then: () -> Unit) = later(700) {
        val b = p.box ?: run { problems.add("nothing painted"); then(); return@later }
        val shot = android.graphics.Bitmap.createBitmap(canvas.width, canvas.height, android.graphics.Bitmap.Config.ARGB_8888)
        android.view.PixelCopy.request(canvas, shot, { result ->
            later(0) {
                val c0 = canvas.view.docToScreen(b[0].toFloat(), b[1].toFloat()); val c1 = canvas.view.docToScreen(b[2].toFloat(), b[3].toFloat())
                val xs = listOf(c0.first, c1.first).map { it.toInt().coerceIn(0, shot.width - 1) }; val ys = listOf(c0.second, c1.second).map { it.toInt().coerceIn(0, shot.height - 1) }
                var red = 0; var blue = 0
                for (y in ys.min()..ys.max() step 2) for (x in xs.min()..xs.max() step 2) {
                    val c = shot.getPixel(x, y); val r = c shr 16 and 255; val g = c shr 8 and 255; val u = c and 255
                    if (r > g + 60 && r > u + 60) red++; if (u > r + 60 && u > g + 40) blue++
                }
                val l = canvas.layers
                Log.i(BenchRunner.TAG, "moves screen $at: copy=$result red=$red blue=$blue layers=${l.layers.map { "${it.name}:${it.visible}:${it.opacity}" }} active=${l.activeId}")
                check(red > 200 && blue > 200) { "$at, the paint is in the layer but not on the screen (red $red, blue $blue)" }
                then()
            }
        }, ui)
    }

    private fun copies(next: () -> Unit) = fresh { _, was ->
        take(was, cut = false) { paste { page { two -> paste { page { three ->
            val a = was.box!!; val b = two.box; val c = three.box
            if (b == null || c == null) problems.add("the paint is gone")
            else {
                check(b[0] == a[0] && c[0] == a[0]) { "the original moved" }
                val step = b[2] - a[2]
                check(step > 4) { "the first copy is on top of the original" }
                check(c[2] - b[2] == step && c[3] - b[3] == step) { "the second copy is not one more step on: ${a.toList()} ${b.toList()} ${c.toList()}" }
            }
            check(three.undo == was.undo + 2) { "two pastes took ${three.undo - was.undo} steps" }
            next()
        } } } } }
    }

    private fun hidden(next: () -> Unit) = fresh { first, was ->
        take(was, cut = false) {
            val second = newLayer()
            canvas.setLayerVisible(second, false)
            later { paste {
                check(canvas.layers[second]?.visible == true) { "the layer pasted onto is still hidden" }
                check("shown again" in said()) { "nothing was said: ${said()}" }
                page { there ->
                    check(there.same(was)) { "it is not where it was" }
                    // now a loop on a hidden layer: another layer's paint, or words, but never the paint nobody sees
                    tool.end(); canvas.setLayerVisible(second, false); canvas.setLayerVisible(first, false); select.lastNote = null
                    val b = was.box!!
                    tool.selectAllPaint(b[0] - 9.0, b[1] - 9.0, b[2] + 10.0, b[3] + 10.0)
                    later {
                        check(tool.selection == null && "is hidden" in said()) { "hidden paint was selected: ${tool.selection != null} ${said()}" }
                        next()
                    }
                }
            } }
        }
    }

    private fun locked(next: () -> Unit) = fresh { _, was ->
        take(was, cut = false) {
            val second = newLayer()
            canvas.setLayerLocked(second, true)
            later { paste { page { there ->
                check(there.box == null) { "a locked layer was painted on" }
                check("is locked" in said()) { "nothing was said: ${said()}" }
                next()
            } } }
        }
    }

    private fun masked(next: () -> Unit) = fresh { _, was ->
        take(was, cut = false) {
            val second = newLayer()
            canvas.addMask(second)
            later {
                canvas.setEditingMask(true)
                brush(300f); stroke(.1f, .4f, .9f, 0xFF000000.toInt())
                later(1300) { stroke(.1f, .48f, .9f, 0xFF000000.toInt()); later(1300) {
                    canvas.setEditingMask(false)
                    later { paste { page { there ->
                        check(there.same(was)) { "it is not where it was" }
                        check("mask" in said() && "hides it" in said()) { "nothing was said about the mask: ${said()}" }
                        next()
                    } } }
                } }
            }
        }
    }

    private fun clipped(next: () -> Unit) = fresh { _, was ->
        take(was, cut = false) {
            newLayer()   // with nothing on it
            val top = newLayer()
            canvas.setClip(top, true)
            later { paste { page { there ->
                check(there.same(was)) { "it is not where it was" }
                check("is clipped to" in said()) { "nothing was said about the clip: ${said()}" }
                next()
            } } }
        }
    }

    private fun offPage(next: () -> Unit) = fresh { _, was ->
        val b = was.box!!
        check(tool.selectAllPaint(b[0] - 9.0, b[1] - 9.0, b[2] + 10.0, b[3] + 10.0)) { "the paint could not be selected" }
        later {
            val q = tool.boxDoc!!; val by = -(b[0] + b[2]) / 2f
            tool.beginBox(); tool.boxTo(FloatArray(8) { i -> if (i % 2 == 0) q[i] + by else q[i] })
            check(tool.commitBox()) { "the paint could not be moved" }
            later { page { half ->
                check(half.box!!.let { it[0] < 0 && it[2] > 0 }) { "it is not half off the page: ${half.box.toList()}" }
                take(half, cut = true) { newLayer(); later { paste { page { there ->
                    check(there.same(half)) { "the part off the page was lost or moved: ${half.box.toList()} to ${there.box?.toList()}" }
                    next()
                } } } }
            } }
        }
    }

    private fun huge(next: () -> Unit) = fresh(3600, 3200, across = .96f) { _, first ->
        brush(90f); stroke(.02f, .05f, .98f, 0xFF208040.toInt())
        later(1500) { stroke(.02f, .95f, .98f, 0xFF806020.toInt()); later(1500) { page { was ->
            take(was, cut = true) { if (PaintClipboard.clip == null) {
                // not enough memory on this device: said, and nothing was taken away
                Log.i(BenchRunner.TAG, "moves huge refused: ${said()}")
                check("Try a smaller" in said() || "smaller part" in said()) { "refused without a word: ${said()}" }
                page { p -> check(p.same(was)) { "paint went although the cut was refused" }; next() }
            } else newLayer().let { later { paste { later(2500) { page { there ->
                check(there.same(was)) { "a huge selection did not come back exactly: ${was.box?.toList()} to ${there.box?.toList()} ${said()}" }
                check(first.box != null) { "nothing painted" }
                next()
            } } } } } }
        } } }
    }

    private fun otherDrawing(next: () -> Unit) = fresh { _, was ->
        take(was, cut = false) {
            canvas.benchFreshDrawing(500, 400) { later(900) { paste { page { there ->
                val a = was.box!!; val b = there.box
                if (b == null) problems.add("nothing was pasted")
                else {
                    check(b[2] - b[0] == a[2] - a[0] && b[3] - b[1] == a[3] - a[1]) { "its size changed" }
                    check(b[2] > 0 && b[3] > 0 && b[0] < 500 && b[1] < 400) { "it is beside the page: ${b.toList()}" }
                    check(there.sameMoved(was, b[0] - a[0], b[1] - a[1])) { "its pixels changed" }
                }
                next()
            } } } }
        }
    }

    private fun drawLine(then: () -> Unit) {
        brush(10f); canvas.editableLines = true
        stroke(.3f, .62f, .7f, 0xFF101010.toInt())
        later(1500, then)
    }

    private fun lines(next: () -> Unit) = fresh { first, _ -> drawLine {
        tool.selectAllLines()
        val line = tool.benchActiveLines().singleOrNull() ?: run { problems.add("no line"); next(); return@drawLine }
        val was = line.geometry
        LineSelectionClipboard.clearForTests()
        select.copyForBench(cut = true)
        val board = canvas.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        // every step waits for the drawing thread (a page read): software graphics can be seconds behind
        once({ LineSelectionClipboard.hasLines && board.primaryClipDescription?.label?.toString() == "Joy Brush lines" }, 150) { page { _ ->
            check(tool.benchActiveLines().isEmpty()) { "the cut line is still there" }
            otherApps("lines", (was.xs.max() - was.xs.min()).toFloat())
            val second = newLayer()
            page { _ -> select.pasteCopiedLines(); page { _ ->
                val there = tool.benchActiveLines()
                check(there.size == 1 && canvas.activeLayerId == second) { "${there.size} lines on the other layer: ${said()}" }
                check(there.singleOrNull()?.geometry?.let { it.xs.contentEquals(was.xs) && it.ys.contentEquals(was.ys) } == true) { "the line moved" }
                select.pasteCopiedLines()
                page { _ ->
                    val two = tool.benchActiveLines()
                    val d = two.firstOrNull { it.address != there.firstOrNull()?.address }?.geometry?.let { (it.xs[0] - was.xs[0]).toFloat() } ?: 0f
                    check(two.size == 2 && d >= 1f && abs(d - Math.round(d)) < .01f) { "the second copy is ${d} px on, ${two.size} lines" }
                    canvas.selectLayer(first)
                    later { canvas.undo(); canvas.undo(); page(second) {
                        check(tool.benchActiveLines().isEmpty()) { "two Undos from another layer left ${tool.benchActiveLines().size} pasted lines" }
                        next()
                    } }
                }
            } }
        } }
    } }

    /** What another app would paste now: a picture of [what], about [wide] document px across. */
    private fun otherApps(what: String, wide: Float) {
        val board = canvas.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val label = board.primaryClipDescription?.label?.toString()
        check(label == "Joy Brush $what") { "another app would paste \"$label\"" }
        val uri = board.primaryClip?.getItemAt(0)?.uri ?: run { problems.add("no picture on the phone's clipboard"); return }
        val b = canvas.context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        check(b != null && b.width >= wide && b.width < wide + 60 && (0 until b.height).any { y -> (0 until b.width).any { x -> b.getPixel(x, y) ushr 24 > 200 } }) {
            "the picture of the $what is ${b?.width} x ${b?.height}, for $wide px"
        }
    }

    private fun mixed(next: () -> Unit) = fresh { _, _ -> drawLine {
        val all = tool.benchActiveLines().map { SelectionLine(it.address, it.geometry) }
        val w = canvas.pageWidth.toDouble(); val h = canvas.pageHeight.toDouble()
        val loop = listOf(Pt(.1 * w, .3 * h), Pt(.9 * w, .3 * h), Pt(.9 * w, .75 * h), Pt(.1 * w, .75 * h))
        fun read(take: SelectionState.Take) { tool.state.loop(loop, all, all, SelectionState.Reading(), false); tool.reread(SelectionState.Reading(take = take)) }
        read(SelectionState.Take.LINES)
        later {
            LineSelectionClipboard.clearForTests(); select.copyForBench(cut = false)
            once({ LineSelectionClipboard.hasLines }) { later {
                check("paint inside the loop wasn't" in said()) { "nothing was said about the paint: ${said()}" }
                read(SelectionState.Take.PIXELS)
                later {
                    PaintClipboard.clearForTest(); select.copyForBench(cut = true)
                    once({ PaintClipboard.clip != null }) { later {
                        check("line inside the loop stayed" in said()) { "nothing was said about the line: ${said()}" }
                        check(tool.benchActiveLines().size == 1) { "the line went with the paint" }
                        next()
                    } }
                }
            } }
        }
    } }
}
