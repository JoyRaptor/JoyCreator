package cc.joycreator.joybrush.android.bench

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.io.AndroidStillEncoder
import cc.joycreator.joybrush.androidkit.io.BoardExport
import cc.joycreator.joybrush.androidkit.io.BoardExportRequest
import cc.joycreator.joybrush.androidkit.io.ExportPicture
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.io.OraExport
import cc.joycreator.joybrush.androidkit.io.PictureFormat
import cc.joycreator.joybrush.androidkit.io.PngWriter
import cc.joycreator.joybrush.androidkit.io.PsdExport
import cc.joycreator.joybrush.androidkit.io.SvgDrawingExport
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.UnibrushModes
import cc.joycreator.joybrush.core.chrome.BoardExportLayout.Format
import cc.joycreator.joybrush.core.chrome.BoardExportLayout.Scope
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.paint.Tiles
import org.json.JSONObject
import java.io.File
import kotlin.math.sin

/**
 * `jb_bench exports` (12-24): drawings made of editable lines, each sent out every way JoyBrush can: PNG, JPEG, WebP, PSD,
 * OpenRaster and SVG, and for frames the PNG frames, the GIF and the sheet Studio and SpriteLab are handed. A turned and
 * flipped flat nib, a picture brush, watercolour, lines clipped to other lines and to a hidden layer, a mask, all of them
 * at once, a page of 16 px and one of 4096. The files, the canvas as the screen showed it (`screen.png`) and as its tiles
 * hold it (`canvas.png`) are left in the cache folder; `tools/exports_match_canvas.py` opens and compares them on the PC.
 * Never saves over anything.
 */
class ExportsBench(private val canvas: JbCanvasView, private val screen: WordsBench.Screen, private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val refusedBefore = canvas.onRefused
    private val editableBefore = canvas.editableLines
    private val pngsBefore = canvas.brushPngs
    private val tool get() = screen.select!!.tool
    private var active = true
    private var failed = 0
    private var problems = ArrayList<String>()
    private var numbers = JSONObject()
    private val root = File(canvas.context.cacheDir, "exports-bench")

    fun abort(): Boolean { if (!active) return false; cleanup(); return true }
    private fun cleanup() { active = false; ui.removeCallbacksAndMessages(null); canvas.onRefused = refusedBefore; canvas.editableLines = editableBefore; canvas.brushPngs = pngsBefore }

    private class Case(val name: String, val w: Int = 0, val h: Int = 0, val draw: (() -> Unit) -> Unit)

    fun start() {
        if (screen.select == null) { Log.i(BenchRunner.TAG, "exports TOTAL failed=no Select tool"); cleanup(); finished(); return }
        canvas.brushPngs = cc.joycreator.joybrush.androidkit.UnibrushResources()::pngs   // the picture brush's own pictures
        canvas.onRefused = { problems.add("refused: $it"); refusedBefore?.invoke(it) }
        root.deleteRecursively(); root.mkdirs()
        val cases = ArrayDeque(listOf(
            Case("nib") { done -> brush(nib); line(.35f, RED) { line(.55f, BLUE) { edit(done) { quarter(); check(tool.flip(true)) { "no flip" } } } } },
            Case("picture") { done -> brush(picture); line(.35f, RED) { line(.42f, BLUE) { edit(done) { quarter() } } } },
            Case("watercolour") { done -> brush(wash); line(.35f, RED) { line(.4f, BLUE, done) } },
            Case("clipped") { done -> brush(ink(90f)); line(.4f, RED) { layer { id -> canvas.setClip(id, true); brush(nib); line(.38f, BLUE) { line(.43f, GREEN, done) } } } },
            Case("clipped to hidden") { done -> brush(ink(40f)); line(.6f, GREEN) { layer { base -> brush(ink(90f)); line(.4f, RED) { layer { id ->
                canvas.setClip(id, true); brush(nib); line(.38f, BLUE) { canvas.setLayerVisible(base, false); later(done) } } } } } },
            Case("masked") { done -> brush(nib); line(.4f, RED) { val id = canvas.activeLayerId; canvas.addMask(id); later { canvas.setEditingMask(true)
                brush(ink(200f)); canvas.editableLines = false
                line(.4f, 0xFF000000.toInt(), from = .5f) { canvas.editableLines = true; canvas.setEditingMask(false); later(done) } } } },
            Case("everything") { done -> brush(ink(110f)); line(.35f, RED) { line(.6f, GREEN) { layer { clip -> canvas.setClip(clip, true); brush(wash); line(.36f, BLUE) {
                layer { top -> brush(picture); line(.45f, GREEN) { brush(nib); line(.5f, RED) {
                    canvas.setLayerBlend(top, BlendMode.MULTIPLY); canvas.commitLayerOpacity(canvas.layers, top, .6f); later(done) } } } } } } } },
            Case("tiny", 16, 16) { done -> brush(ink(5f)); line(.5f, RED, done) },
            Case("huge", 4096, 4096) { done -> brush(nib.copy(size = Param(220f))); line(.3f, RED) { brush(ink(60f)); line(.7f, BLUE, done) } },
        ))
        fun next() {
            if (!active) return
            val c = cases.removeFirstOrNull() ?: run { frames { report("frames"); Log.i(BenchRunner.TAG, "exports TOTAL failed=$failed"); Log.i(BenchRunner.TAG, "done"); cleanup(); finished() }; return }
            problems = ArrayList(); numbers = JSONObject()
            val go = { later { canvas.editableLines = true; c.draw { settled { out(c.name) { report(c.name); later { next() } } } } } }
            if (c.w > 0) canvas.benchFreshDrawing(c.w, c.h) { go() } else canvas.benchFreshDrawing { go() }
        }
        once({ canvas.pageWidth > 100 && canvas.pageHeight > 100 }, 100) { next() }
    }

    private fun report(name: String) {
        if (problems.isNotEmpty()) failed++
        Log.i(BenchRunner.TAG, JSONObject().put("exports", name).put("pass", problems.isEmpty()).put("problems", problems.joinToString("; ")).put("numbers", numbers).toString())
        Log.i(BenchRunner.TAG, "exportsShot ${name.replace(' ', '_')}")
    }
    private fun check(ok: Boolean, words: () -> String) { if (!ok) problems.add(words()) }
    private fun later(then: () -> Unit) = later(700, then)
    private fun later(ms: Long, then: () -> Unit) {
        ui.postDelayed({ if (active) try { then() } catch (e: Exception) {
            Log.w(BenchRunner.TAG, e); Log.i(BenchRunner.TAG, "exports TOTAL failed=stopped by $e"); cleanup(); finished()
        } }, ms)
    }
    private fun once(ready: () -> Boolean, left: Int, then: () -> Unit) { later(200) { if (ready() || left == 0) then() else once(ready, left - 1, then) } }

    // ── drawing ──

    private fun builtIn(id: String) = BrushLibrary.builtIn().first { it.id == "joybrush.$id" }
    private fun ink(size: Float): BrushPreset = builtIn("ink").let { it.copy(size = Param(size)) }
    /** A flat pen held at 35 degrees: thick one way, thin the other, so a wrong turn shows. */
    private val nib get() = ink(46f).let { it.copy(tip = it.tip.copy(aspect = .8f, angle = Param(35f), followDirection = false)) }
    private val picture get() = UnibrushModes.presets().first { it.id == "unibrush.texture" }.copy(size = Param(60f))
    private val wash get() = builtIn("watercolour").copy(size = Param(70f))
    private fun brush(p: BrushPreset) { canvas.preset = p }

    private fun line(y: Float, argb: Int, then: () -> Unit) = line(y, argb, .15f, then)
    private fun line(y: Float, argb: Int, from: Float, then: () -> Unit) {
        canvas.colorArgb = argb
        val w = canvas.pageWidth; val h = canvas.pageHeight; val had = canvas.lineSnapshot.planes.values.sumOf { it.size }
        val path = List(60) { i -> (from + (.85f - from) * i / 59f) * w to (y + .06f * sin(i / 6f)) * h }
        check(canvas.drawStrokeAsPen(path)) { "the stroke did not start" }
        val drawn = canvas.editableLines
        once({ !drawn || canvas.lineSnapshot.planes.values.sumOf { it.size } > had }, 300) {
            if (drawn) check(canvas.lineSnapshot.planes.values.sumOf { it.size } > had) { "the stroke was not kept as a line: ${canvas.lastLineRefusal}" }
            later(then)
        }
    }
    private fun layer(then: (String) -> Unit) { check(canvas.addLayer()) { "no new layer" }; later { then(canvas.activeLayerId) } }
    /** All lines in the hand, changed by [change], and put down. */
    private fun edit(done: () -> Unit, change: () -> Unit) {
        check(tool.selectAllLines()) { "the lines could not be selected" }
        later { change(); later { tool.end(); later(done) } }
    }
    private fun quarter() {
        val q = tool.boxDoc?.copyOf() ?: run { problems.add("no box"); return }
        val cx = (q[0] + q[4]) / 2; val cy = (q[1] + q[5]) / 2
        for (i in 0 until 4) { val x = q[i * 2]; val y = q[i * 2 + 1]; q[i * 2] = cx - (y - cy); q[i * 2 + 1] = cy + (x - cx) }
        tool.beginBox(); check(tool.boxTo(q) && tool.commitBox()) { "no quarter turn" }
    }
    /** The canvas has drawn everything and nothing is wet or running. */
    private fun settled(left: Int = 60, then: () -> Unit) {
        canvas.benchState(readPixels = false) { s, _ -> if (active) { if (s?.idle == true || left == 0) later(1500, then) else later(500) { settled(left - 1, then) } } }
    }

    // ── sending out ──

    private fun folder(name: String) = File(root, name.replace(' ', '_')).apply { mkdirs() }

    private fun out(name: String, then: () -> Unit) {
        val dir = folder(name); val w = canvas.pageWidth; val h = canvas.pageHeight
        screenPicture(File(dir, "screen.png"), w, h) { tiles(File(dir, "canvas.png"), RectPx(0, 0, w, h)) {
            canvas.snapshot({ snap -> Thread {
                val page = RectPx(0, 0, w, h)
                val shown = try { ExportPicture.asShown(snap) } catch (e: Exception) { problem("asShown: $e"); null }
                if (shown != null) {
                    file(dir, "plain.png") { it.write(AndroidStillEncoder.encodeRegion(shown, page, false, PictureFormat.PNG)) }
                    file(dir, "paper.png") { it.write(AndroidStillEncoder.encodeRegion(shown, page, true, PictureFormat.PNG)) }
                    file(dir, "plain.jpg") { it.write(AndroidStillEncoder.encodeRegion(shown, page, false, PictureFormat.JPEG)) }
                    file(dir, "plain.webp") { it.write(AndroidStillEncoder.encodeRegion(shown, page, false, PictureFormat.WEBP)) }
                    file(dir, "plain.psd") { PsdExport.write(it, shown, "", null, false, region = page, spoolDir = dir, onWarning = ::heard) }
                    file(dir, "plain.ora") { OraExport.write(it, shown, "", null, false, region = page, brushLookup = null, onWarning = ::heard) }
                }
                file(dir, "plain.svg") { out -> SvgDrawingExport.encode(snap, page, null).let { out.write(it.svg.toByteArray()); it.warnings.forEach(::heard) } }
                ui.post { if (active) later(then) }
            }.start() }, { why -> ui.post { if (active) { problems.add("no picture: $why"); later(then) } } })
        } }
    }
    private fun heard(words: String) = synchronized(numbers) { numbers.accumulate("said", words); Unit }
    private fun problem(words: String) = synchronized(numbers) { problems.add(words); Unit }
    private fun file(dir: File, name: String, write: (java.io.OutputStream) -> Unit) {
        val at = System.nanoTime()
        try { File(dir, name).outputStream().buffered().use(write) } catch (e: Throwable) { Log.w(BenchRunner.TAG, e); File(dir, name).delete(); problem("$name: $e") }
        synchronized(numbers) { numbers.put("$name ms", (System.nanoTime() - at) / 1_000_000) }
    }

    /** What the screen shows of the page, no buttons: the canvas's own surface. */
    private fun screenPicture(to: File, w: Int, h: Int, then: () -> Unit) {
        val shot = Bitmap.createBitmap(canvas.width, canvas.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(canvas, shot, { result ->
            later(0) {
                val a = canvas.view.docToScreen(0f, 0f); val b = canvas.view.docToScreen(w.toFloat(), h.toFloat())
                check(result == PixelCopy.SUCCESS) { "the screen could not be read: $result" }
                File(to.path.removeSuffix(".png") + ".json").writeText(JSONObject().put("x0", a.first).put("y0", a.second).put("x1", b.first).put("y1", b.second).toString())
                to.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                then()
            }
        }, ui)
    }

    /** The active layer's own tiles in [r], for drawings of one layer; nothing for the big page (its screen picture says enough). */
    private fun tiles(to: File, r: RectPx, then: () -> Unit) {
        if (r.w.toLong() * r.h > 8_000_000L || canvas.layers.layers.size > 1 || canvas.layers.layers.any { it.hasMask }) { then(); return }
        canvas.benchState { s, why -> if (active) {
            val px = ByteArray(r.w * r.h * 4)
            for ((k, t) in s?.planes?.get("visible") ?: run { problems.add("no tiles: $why"); emptyMap() }) for (y in 0 until Tiles.SIZE) for (x in 0 until Tiles.SIZE) {
                val i = (y * Tiles.SIZE + x) * 4; val a = t[i + 3].toInt() and 255
                val dx = Tiles.tx(k) * Tiles.SIZE + x - r.x; val dy = Tiles.ty(k) * Tiles.SIZE + y - r.y
                if (a == 0 || dx !in 0 until r.w || dy !in 0 until r.h) continue
                val o = (dy * r.w + dx) * 4
                for (c in 0..2) px[o + c] = minOf(255, ((t[i + c].toInt() and 255) * 255 + a / 2) / a).toByte()
                px[o + 3] = a.toByte()
            }
            to.writeBytes(PngWriter.encode(r.w, r.h, px)); later(0) { then() }
        } }
    }

    // ── frames ──

    /** A clip of two frames, a turned nib on one and a picture brush on the other, both running off its edge. */
    private fun frames(then: () -> Unit) {
        problems = ArrayList(); numbers = JSONObject()
        canvas.benchFreshDrawing { later {
            val rect = RectPx(200, 300, 512, 384); var n = 0
            canvas.editBoards { d -> BoardDocumentOps.createAnimation(d, "Clip", rect) { "ex-${++n}" } }
            settled {
                val board = canvas.boardDocument!!.boards.first { it.name == "Clip" }.id
                fun off(y: Float, argb: Int, next: () -> Unit) {
                    canvas.colorArgb = argb
                    check(canvas.drawStrokeAsPen(List(50) { i -> (120f + 14f * i) to (y + 40f * sin(i / 6f)) })) { "the stroke did not start" }
                    later(1500, next)
                }
                canvas.editableLines = true; brush(nib)
                off(420f, RED) { edit({
                    canvas.editBoards { d -> RegionDocumentOps.addFrame(d, board, NewFrame.BLANK) { "ex-${++n}" } }
                    settled { brush(picture); off(520f, BLUE) { settled { sheets(board, rect, then) } } }
                }) { check(tool.flip(true)) { "no flip" } } }
            }
        } }
    }

    private fun sheets(board: String, rect: RectPx, then: () -> Unit) {
        val dir = folder("frames"); val ids = canvas.boardDocument!!.boards.first { it.id == board }.frames.map { it.id }
        check(ids.size == 2) { "${ids.size} frames" }
        fun each(i: Int, done: () -> Unit) {
            if (i == ids.size) { done(); return }
            canvas.selectBoardFrame(board, ids[i]); settled { tiles(File(dir, "canvas_$i.png"), rect) { each(i + 1, done) } }
        }
        each(0) { canvas.snapshot({ snap -> Thread {
            fun stage(format: Format) = try {
                val doc = snap.doc
                val ask = BoardExportRequest(doc.id, board, BoardKind.ANIMATION, Scope.ANIMATION, format, ids[0], null, null, ids, emptyList(), false)
                BoardExport.stage(ExportPicture.asShown(snap), ask, canvas.context.cacheDir, onWarning = ::heard).use { s ->
                    for (f in s.files) f.file.copyTo(File(dir, "${format.name.lowercase()}__${f.file.name}"), overwrite = true)
                }
            } catch (e: Throwable) { Log.w(BenchRunner.TAG, e); problem("$format: $e") }
            stage(Format.GIF); stage(Format.PNG_FRAMES); stage(Format.SPRITE_SHEET)
            // The same clip after a save and a reopen, as another day's export finds it.
            try {
                val kept = File(canvas.context.cacheDir, "exports-bench.joybrush")
                cc.joycreator.joybrush.androidkit.io.JbArchive.save(kept, snap)
                val again: JbContents = cc.joycreator.joybrush.androidkit.io.JbArchive.open(kept, null)
                for ((i, id) in ids.withIndex()) File(dir, "reopened_$i.png").writeBytes(
                    cc.joycreator.joybrush.androidkit.io.CanvasPng.encodeBoard(ExportPicture.asShown(again), board, false, frameId = id))
                kept.delete()
            } catch (e: Throwable) { Log.w(BenchRunner.TAG, e); problem("reopened: $e") }
            ui.post { if (active) later(then) }
        }.start() }, { why -> ui.post { if (active) { problems.add("no picture: $why"); later(then) } } }) }
    }

    private companion object { const val RED = 0xFFB03020.toInt(); const val BLUE = 0xFF2050C0.toInt(); const val GREEN = 0xFF208040.toInt() }
}
