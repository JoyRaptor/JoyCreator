package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.gl.GrainTextures
import cc.joycreator.joybrush.androidkit.io.CanvasPng
import cc.joycreator.joybrush.androidkit.io.ExportPicture
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.PaperExtras
import cc.joycreator.joybrush.androidkit.io.PaperResources
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.paper.PaperFiles
import java.io.File
import java.util.zip.CRC32

/**
 * PAP-c, the bench step `papers [folder]`: how this phone reads the papers' grey pictures, and what a drawing on one looks
 * like after saving, opening again and exporting.
 *
 * Every shipped surface is read as the app reads it; its checksum, and the checksum of the slopes made from it, are logged
 * for `tools/cloud/emulator/paper_check.py`, which works both out on the PC from the same files. [folder] holds one paper
 * file of a person's own (a grey JPEG height), taken in as `Supplies/Papers` takes it; the heights read from it are left in
 * the cache as `papers/jpeg.grey`. Then, on that paper and on a shipped one: a real save, a real open and two exports.
 */
class PaperBench(private val canvas: JbCanvasView, private val folder: String, private val done: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val out = File(canvas.context.cacheDir, "papers").apply { mkdirs() }

    private fun say(m: String) { Log.i(BenchRunner.TAG, "then: papers: $m") }

    private fun crc(b: ByteArray): String = CRC32().apply { update(b) }.value.toString(16).padStart(8, '0')

    fun start() = Thread({
        var own: String? = null
        try {
            for (s in PaperResources.shipped.surfaces) read(s.file)
            say("read all; heap ${Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }} of ${Runtime.getRuntime().maxMemory() shr 20} MB")
            own = adopt()
        } catch (t: Throwable) { say("FAILED reading ${t.javaClass.simpleName}: ${t.message}") }
        val shipped = PaperResources.shipped.surfaces.first { !it.packed && it.size == 2048 }.id
        ui.post { drawingOn(shipped) { if (own == null) end() else drawingOn(own) { end() } } }
    }, "bench-papers").start()

    private fun end() { say("DONE"); done() }

    /** One surface picture, as [GrainTextures] and the exports read it. */
    private fun read(file: String, keep: String? = null) {
        val bmp = GrainTextures.loadPackagedBitmap("paper", file) ?: run { say("FAILED $file does not open"); return }
        val w = bmp.width; val h = bmp.height
        val rgba = GrainTextures.rgbaBytes(bmp)
        bmp.recycle()
        val grey = ByteArray(w * h) { rgba[it * 4] }
        val same = (0 until w * h).all { rgba[it * 4 + 1] == grey[it] && rgba[it * 4 + 2] == grey[it] }
        val made = GrainTextures.expandSurface(file, rgba, w, h)
        say("read $file ${w}x$h grey=$same first=${crc(grey)} made=${crc(made)}")
        if (keep != null) File(out, keep).writeBytes(grey)
    }

    /** The person's paper in [folder], added as [cc.joycreator.joybrush.android.library.SuppliesPapers] adds it; its surface's id. */
    private fun adopt(): String? {
        if (folder.isBlank()) return null
        val dir = File(folder)
        val file = dir.listFiles().orEmpty().firstOrNull { it.name.endsWith(".paper.json") } ?: run { say("FAILED no paper file in $folder"); return null }
        val why = ArrayList<String>()
        val a = PaperFiles.adopt(PaperFiles.parse(file.readText()), "Supplies/Papers/" + file.name, PaperResources.shipped, why)
            ?: run { say("FAILED the paper was left out: $why"); return null }
        PaperExtras.set(listOf(a)) { name -> a.pictures[name]?.let { File(dir, it).readBytes() } }
        read(a.surface!!.file, "jpeg.grey")
        return a.surface!!.id
    }

    /** Put the drawing on [surface]; save it, open the file, export both: the paper and every exported pixel must be the same. */
    private fun drawingOn(surface: String, next: () -> Unit) {
        val paper = Paper(color = "#E8E0D0", textureId = surface, textureScale = 1.5f, includeInExport = true, light = true)
        canvas.applyDocumentPaper(paper)
        ui.postDelayed({
            canvas.snapshot({ a ->
                Thread({
                    var again: cc.joycreator.joybrush.androidkit.io.JbContents? = null
                    try {
                        val file = File(out, "drawing.joybrush")
                        file.delete()
                        JbArchive.save(file, a)
                        val b = JbArchive.open(file)
                        again = b
                        val warned = ArrayList<String>()
                        val before = CanvasPng.encode(ExportPicture.asShown(a), true) { warned += it }
                        val after = CanvasPng.encode(ExportPicture.asShown(b), true) { warned += it }
                        val short = if (surface.startsWith("x")) "own" else "shipped"
                        File(out, "$short.png").writeBytes(after)
                        val bmp = android.graphics.BitmapFactory.decodeByteArray(after, 0, after.size)
                        val row = IntArray(bmp.width)
                        bmp.getPixels(row, 0, bmp.width, 0, bmp.height - 1, bmp.width, 1)
                        val tones = row.toSet().size
                        val ok = b.doc.paper == paper && a.doc.paper == paper && before.contentEquals(after) && warned.isEmpty() && tones > 8
                        say("${if (ok) "PASS" else "FAILED"} $short $surface: paper kept ${b.doc.paper == paper}, export the same ${before.contentEquals(after)}, " +
                            "$tones tones along the bottom row, warnings $warned")
                    } catch (t: Throwable) { say("FAILED on $surface ${t.javaClass.simpleName}: ${t.message}") }
                    ui.post {
                        val c = again
                        if (c == null) next()
                        else canvas.load(c, { why -> say("FAILED to open on screen: $why"); next() }) {
                            say("opened again on $surface: ${if (canvas.paper.surface?.id == surface && canvas.paper.light) "PASS" else "FAILED: ${canvas.paper.surface?.id}"}")
                            ui.postDelayed({ next() }, 6_000)       // long enough for a picture of the screen
                        }
                    }
                }, "bench-papers-save").start()
            }, { why -> say("FAILED snapshot: $why"); next() })
        }, 2_000)
    }
}
