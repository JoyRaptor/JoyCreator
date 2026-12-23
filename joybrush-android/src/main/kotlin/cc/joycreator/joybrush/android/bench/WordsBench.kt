package cc.joycreator.joybrush.android.bench

import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.android.JoybotHands
import cc.joycreator.joybrush.android.select.PaintClipboard
import cc.joycreator.joybrush.android.select.SelectController
import cc.joycreator.joybrush.android.text.PlainLetters
import cc.joycreator.joybrush.android.text.TextTool
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.io.ExportPicture
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * `jb_bench words` (edge hunt 12-23): words of every script and size, and drawn shapes tiny and huge, on a fresh drawing that
 * is never saved. Each: placed; turned and sized in the Select box; duplicated and undone; given another font (it stays where
 * it is, as big as it is), undone and redone; copied to another drawing. The PNG is compared with the page here; both files
 * are left in the app's cache for the computer, which draws the SVG in a browser and compares it with the PNG.
 * One JSON line each on [BenchRunner.TAG].
 */
class WordsBench(private val canvas: JbCanvasView, private val screen: Screen, private val finished: () -> Unit) {
    /** What only the drawing screen can do; its own code runs, as from the buttons. */
    interface Screen {
        val select: SelectController?
        val text: TextTool
        val outFolder: File
        fun export(contents: JbContents, svg: Boolean, paper: Boolean): ByteArray
    }

    private class Case(val name: String, val words: String, val font: String, val px: Double, val wrapEm: Double?, val scale: Double = 1.3)

    private val ui = Handler(Looper.getMainLooper())
    private val refusedBefore = canvas.onRefused
    private val editableBefore = canvas.editableLines
    private val g = SelectGestures(canvas)
    private var active = true
    private var failed = 0
    private var problems = ArrayList<String>()

    private val shalom = "\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD"
    private val marhaba = "\u0645\u0631\u062D\u0628\u0627 \u0628\u0627\u0644\u0639\u0627\u0644\u0645"
    private val emoji = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 \uD83C\uDFA8 \uD83C\uDDEB\uD83C\uDDF7"

    fun start() {
        canvas.onRefused = { problems.add("refused: $it") }
        screen.outFolder.mkdirs()
        val s = PlainLetters.families.map { it.key }
        val cases = ArrayDeque(listOf(
            Case("long", List(30) { "the quick brown fox jumps" }.joinToString(" "), s[0], 40.0, 18.0),
            Case("emoji", emoji, s[1], 90.0, null), Case("arabic", marhaba, s[0], 100.0, null), Case("hebrew", shalom, s[1], 100.0, null),
            Case("mixed", "abc $shalom 12 $marhaba $emoji xyz", s[0], 60.0, 12.0), Case("lines", "one\ntwo\n\nfour", s[2 % s.size], 80.0, null),
            Case("tiny", "small print", s[0], 9.0, null), Case("huge", "Big", s[0], 700.0, null, 1.6),
        ))
        fun next() {
            if (!active) return
            val c = cases.removeFirstOrNull() ?: run { shapes(); return }
            problems = ArrayList()
            try { run(c) { report(c.name); ui.postDelayed({ next() }, 300) } } catch (e: Exception) { problems.add(e.toString()); report(c.name); next() }
        }
        next()
    }

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() {
        active = false; ui.removeCallbacksAndMessages(null); g.cancel()
        canvas.onRefused = refusedBefore; canvas.editableLines = editableBefore
    }

    private fun report(name: String) {
        if (problems.isNotEmpty()) failed++
        Log.i(BenchRunner.TAG, JSONObject().put("words", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).toString())
    }

    private fun later(ms: Long = 900, then: () -> Unit) { ui.postDelayed({ if (active) try { then() } catch (e: Exception) { problems.add(e.toString()); Log.w(BenchRunner.TAG, e); report("stopped"); done() } }, ms) }

    /** [then] as soon as [ready], or after 10 s: the emulator's graphics are slow, and the checks after say what is missing. */
    private fun once(ready: () -> Boolean, left: Int = 50, then: () -> Unit) {
        later(200) { if (ready() || left == 0) later(500, then) else once(ready, left - 1, then) }
    }

    private class Page(val tiles: Map<Long, ByteArray>, val undo: Int) {
        /** x0, y0, x1, y1 (inclusive) of what is painted; null = nothing. */
        val box: IntArray? = run {
            val s = Tiles.SIZE; var b: IntArray? = null
            for ((k, t) in tiles) for (i in 3 until t.size step 4) if (t[i].toInt() != 0) {
                val p = i / 4; val x = Tiles.tx(k) * s + p % s; val y = Tiles.ty(k) * s + p / s
                val o = b ?: intArrayOf(x, y, x, y).also { b = it }
                if (x < o[0]) o[0] = x; if (y < o[1]) o[1] = y; if (x > o[2]) o[2] = x; if (y > o[3]) o[3] = y
            }
            b
        }
        fun same(o: Page): Boolean {
            val clear = { t: ByteArray? -> t == null || t.all { it.toInt() == 0 } }
            return (tiles.keys + o.tiles.keys).all { k -> val a = tiles[k]; val b = o.tiles[k]; if (a != null && b != null) a.contentEquals(b) else clear(a) && clear(b) }
        }
    }

    /** The active layer's paint as it is now. */
    private fun page(then: (Page) -> Unit) = canvas.benchState { s, why ->
        if (!active) return@benchState
        if (s == null) problems.add("could not read the page: $why")
        then(Page(s?.planes?.get("visible").orEmpty(), s?.undoDepth ?: -1))
    }

    private fun check(ok: Boolean, words: () -> String) { if (!ok) problems.add(words()) }

    private fun run(c: Case, next: () -> Unit) = canvas.benchFreshDrawing {
        if (!active) return@benchFreshDrawing
        later(700) {
            // an editable line on the layer under the words, so the files hold both kinds
            canvas.preset = BrushLibrary.builtIn().first { it.id == "joybrush.ink" }
            canvas.colorArgb = 0xFF2040C0.toInt(); canvas.editableLines = true
            val w = canvas.pageWidth.toFloat(); val h = canvas.pageHeight.toFloat()
            check(canvas.drawStrokeAsPen(List(40) { (0.1f + 0.02f * it) * w to (0.25f + 0.05f * sin(it / 4f)) * h })) { "the line did not start" }
            later { placed(c, next) }
        }
    }

    private fun placed(c: Case, next: () -> Unit) {
        val layers = canvas.layers.layers.size
        val under = canvas.activeLayerId
        val picture = screen.text.drawn(c.words, c.font, 0xFF101010.toInt(), c.px, c.wrapEm) ?: run { problems.add("nothing was drawn"); next(); return }
        screen.text.placeNew(picture.first, picture.second, c.px, true)
        later {
            val layer = canvas.activeLayerId
            check(canvas.layers.layers.size == layers + 1 && layer != under && canvas.layerText(layer)?.words == c.words) { "the words are not on a layer of their own" }
            // turned 20 degrees, bigger, and moved a part of a pixel, all in one press
            val tool = screen.select?.tool
            val b = tool?.boxDoc
            if (tool == null || b == null) { problems.add("the words are not in the Select box"); next(); return@later }
            val cx = (b[0] + b[4]) / 2; val cy = (b[1] + b[5]) / 2; val a = Math.toRadians(20.0)
            tool.beginBox()
            tool.boxTo(FloatArray(8) { i ->
                val x = (b[i / 2 * 2] - cx) * c.scale; val y = (b[i / 2 * 2 + 1] - cy) * c.scale
                (if (i % 2 == 0) cx + 7.3 + x * cos(a) - y * sin(a) else cy - 11.6 + x * sin(a) + y * cos(a)).toFloat()
            })
            check(tool.commitBox()) { "the box did not take the words" }
            later { page { turned -> sized(c, layer, turned, next) } }
        }
    }

    private fun shown(layer: String): Double = canvas.layerText(layer)?.let { r -> r.map()?.let(r::letterPxOn) } ?: -1.0

    private fun sized(c: Case, layer: String, turned: Page, next: () -> Unit) {
        val size = shown(layer)
        check(abs(size - c.px * c.scale) < c.px * 0.02) { "the words were not told of the new size: $size, not ${c.px * c.scale}" }
        PaintClipboard.clearForTest()
        screen.select?.copyForBench()
        once({ PaintClipboard.clip != null }) {
            check(PaintClipboard.clip?.words?.words == c.words) { "the copy lost its words" }
            val layers = canvas.layers.layers.size
            screen.select?.duplicateForBench()
            once({ canvas.layers.layers.size > layers }) {
                val copy = canvas.activeLayerId
                check(canvas.layers.layers.size == layers + 1 && copy != layer && canvas.layerText(copy)?.words == c.words) { "Duplicate did not make a text layer of its own" }
                page { twin ->
                    check(twin.box?.let { t -> turned.box?.let { o -> t[2] - t[0] == o[2] - o[0] && t[3] - t[1] == o[3] - o[1] } } == true) { "the duplicate is not the same picture" }
                    canvas.undo()
                    later {
                        check(canvas.layers.layers.size == layers) { "one Undo did not take the duplicate away" }
                        canvas.selectLayer(layer)
                        later(400) { page { back -> check(back.same(turned)) { "the words changed when they were duplicated" }; anotherFont(c, layer, turned, size, next) } }
                    }
                }
            }
        }
    }

    private fun anotherFont(c: Case, layer: String, turned: Page, size: Double, next: () -> Unit) {
        val font = PlainLetters.families.map { it.key }.first { it != c.font }
        screen.text.standingNow(layer) { stand ->
            if (stand == null) { problems.add("the words could not be opened again"); next(); return@standingNow }
            val picture = screen.text.drawn(c.words, font, 0xFF101010.toInt(), stand.shownPx, c.wrapEm)
            if (picture == null) { problems.add("the other font drew nothing"); next(); return@standingNow }
            screen.text.change(layer, stand, picture.first, picture.second, stand.shownPx)
            later {
                page { changed ->
                    check(abs(shown(layer) - size) < size * 0.02) { "another font changed the size: $size to ${shown(layer)}" }
                    val o = turned.box; val n = changed.box
                    if (o == null || n == null) problems.add("the words are gone")
                    else {
                        val off = hypot((o[0] + o[2] - n[0] - n[2]) / 2.0, (o[1] + o[3] - n[1] - n[3]) / 2.0)
                        check(off < size * 0.8) { "another font moved the words by $off px (letters $size px)" }
                    }
                    canvas.undo()
                    later { page { undone ->
                        check(undone.same(turned)) { "Undo did not bring the old font back" }
                        check(canvas.layerText(layer)?.font == c.font) { "Undo left the new font's words: ${canvas.layerText(layer)?.font}" }
                        canvas.redo()
                        later { page { redone ->
                            check(redone.same(changed)) { "Redo is not the changed words" }
                            canvas.commitLayerOpacity(canvas.layers, layer, 0.6f)
                            later(400) { files(c.name, null) { elsewhere(c, next) } }
                        } }
                    } }
                }
            }
        }
    }

    /** Copied words go to another drawing, of another size, and are words there. */
    private fun elsewhere(c: Case, next: () -> Unit) = canvas.benchFreshDrawing(900, 700) {
        if (!active) return@benchFreshDrawing
        later(700) {
            screen.select?.pastePaint()
            later {
                val layer = canvas.activeLayerId
                check(canvas.layerText(layer)?.words == c.words) { "in another drawing the copy is not words" }
                check(abs(shown(layer) - c.px * c.scale) < c.px * 0.02) { "in another drawing the copy's size is ${shown(layer)}" }
                page { there ->
                    val b = there.box
                    check(b != null && b[2] >= 0 && b[3] >= 0 && b[0] < 900 && b[1] < 700) { "the copy is off the other page: ${b?.toList()}" }
                    files(c.name + "_copy", there, next)
                }
            }
        }
    }

    /** The PNG and SVG as the menu writes them, both with and without paper; [page]: the drawing's only paint, compared with the PNG here. */
    private fun files(name: String, page: Page?, then: () -> Unit) = canvas.snapshot({ contents ->
        Thread {
            val said = try {
                val png = screen.export(contents, svg = false, paper = false)
                File(screen.outFolder, "$name.png").writeBytes(png)
                File(screen.outFolder, "$name.svg").writeBytes(screen.export(contents, svg = true, paper = false))
                File(screen.outFolder, "${name}_paper.png").writeBytes(screen.export(contents, svg = false, paper = true))
                File(screen.outFolder, "${name}_paper.svg").writeBytes(screen.export(contents, svg = true, paper = true))
                page?.let { differs(it, png, contents) }
            } catch (e: Throwable) { "the files could not be written: $e" }
            ui.post { if (active) { if (said != null) problems.add(said); then() } }
        }.start()
    }, { why -> problems.add("no snapshot: $why"); then() })

    /** Where [png] is not the page's own paint, in words; null = the same. */
    private fun differs(page: Page, png: ByteArray, contents: JbContents): String? {
        val r = ExportPicture.wholeDrawing(ExportPicture.asShown(contents))
        val o = BitmapFactory.Options().apply { inPremultiplied = false }
        val b = BitmapFactory.decodeByteArray(png, 0, png.size, o) ?: return "the PNG does not open"
        if (b.width != r.w || b.height != r.h) return "the PNG is ${b.width}x${b.height}, not ${r.w}x${r.h}"
        val row = IntArray(b.width); val s = Tiles.SIZE; var bad = 0; var worst = 0
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            for (x in 0 until b.width) {
                val dx = r.x + x; val dy = r.y + y
                val t = page.tiles[Tiles.key(Math.floorDiv(dx, s), Math.floorDiv(dy, s))]
                val i = (Math.floorMod(dy, s) * s + Math.floorMod(dx, s)) * 4
                val a = row[x] ushr 24
                for (k in 0..3) {
                    val want = if (t == null) 0 else t[i + k].toInt() and 0xFF
                    val got = if (k == 3) a else ((row[x] shr (16 - 8 * k)) and 0xFF) * a / 255
                    val d = abs(want - got); if (d > worst) worst = d; if (d > 3) { bad++; break }
                }
            }
        }
        b.recycle()
        return if (bad == 0) null else "the PNG is not the page: $bad px differ, by up to $worst"
    }

    /** Joybot's shapes from a dot to the whole page, as editable lines. */
    private fun shapes() {
        problems = ArrayList()
        canvas.benchFreshDrawing {
            later(700) {
                canvas.preset = BrushLibrary.builtIn().first { it.id == "joybrush.ink" }
                canvas.colorArgb = 0xFF802010.toInt(); canvas.editableLines = true
                val w = canvas.pageWidth.toFloat(); val h = canvas.pageHeight.toFloat()
                val lines = listOf("circle 20 10 1", "circle 50 50 48", "star 50 30 12 5", "ngon 25 60 6 6", "svg M60 60a5 5 0 1110 0 5 5 0 11-10 0z", "rect 5 80 90 15", "arc 75 80 0.6 0 300")
                for (l in lines) for (pts in JoybotHands.shapeStrokes(l, w, h)) check(canvas.drawStrokeAsPen(pts, exact = true)) { "$l did not start" }
                later(1500) {
                    val undoSteps = lines.size
                    page { drawn ->
                        check(drawn.box != null) { "no shape was drawn" }
                        check(drawn.undo == undoSteps) { "$undoSteps shapes took ${drawn.undo} steps" }
                        files("shapes", drawn) { report("shapes"); done() }
                    }
                }
            }
        }
    }

    private fun done() {
        Log.i(BenchRunner.TAG, "words TOTAL failed=$failed")
        Log.i(BenchRunner.TAG, "done")
        cleanup(); finished()
    }
}
