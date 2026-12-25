package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.lines.LineCopyRequest
import cc.joycreator.joybrush.androidkit.lines.LineCopyResult
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.TipShape
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Debug proof on a disposable engine (12-24): lines on a board that is being tiled are the drawing's own lines. Copied,
 * pasted, moved and deleted there they look exactly as on the same board untiled, tiling stays on, each is one Undo; and
 * paint put over them while tiling wraps round the edge, stays inside the tile and is kept in order with the lines.
 */
internal object TiledLinesProbe {
    private const val W = 512
    private const val H = 384
    private const val TOLERANCE = 2
    private val tile = RectPx(64, 64, 320, 224)
    private val ink = BrushPreset(id = "tiled-probe-ink", name = "Probe Ink", size = Param(22f), opacity = Param(1f), flow = Param(1f), smoothing = 0f)

    fun run(): JSONObject {
        val rows = JSONArray(); val report = JSONObject().put("probe", "tiledLines").put("rows", rows)
        val engine = GlPaintEngine(); val names = IntArray(2)
        var failed = 0; var ran = 0
        fun picture(): ByteArray {
            engine.draw(W, H, floatArrayOf(2f / W, 0f, 0f, 0f, -2f / H, 0f, -1f, 1f, 1f), 0xFFFFFFFF.toInt(), names[1])
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, names[1])
            val buf = ByteBuffer.allocateDirect(W * H * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, W, H, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            return ByteArray(W * H * 4).also { buf.rewind(); buf.get(it) }
        }
        fun red(p: ByteArray, x: Int, y: Int) = p[((H - 1 - y) * W + x) * 4].toInt() and 255
        fun same(a: ByteArray, b: ByteArray, what: String) {
            val off = a.indices.count { abs((a[it].toInt() and 255) - (b[it].toInt() and 255)) > TOLERANCE }
            check(off == 0) { "$what: $off values differ" }
        }
        fun row(name: String, block: () -> Unit) {
            ran++
            val r = JSONObject().put("name", name)
            try { block(); r.put("passed", true) } catch (e: Throwable) {
                failed++; r.put("passed", false).put("error", e.message ?: e.toString())
                while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* the next row starts clean */ }
            }
            rows.put(r); android.util.Log.i("JoyBrushPerf", "tiledLines $r")
        }
        fun load(tiled: Boolean) {
            engine.resetDocument(); engine.addLayer("L")
            engine.setBoardDocument(JbDocument(id = "tiled", name = "Tiled",
                boards = listOf(Board("board", "Pattern", BoardKind.CANVAS, tile)),
                layers = listOf(Layer("L", "L", LayerKind.PAINT, sharedCelId = "cel", cels = listOf(Cel("cel")))),
                activeLayerId = "L", activeBoardId = "board"))
            if (tiled) engine.setTileBoard("board")
        }
        /** A bent line from x 90 to 310 at [y], or across the right edge when [across]. */
        fun line(id: String, y: Float, across: Boolean = false) = AddressedStroke(LineAddress("L", "cel", id),
            StrokeRecord(id = id, brushId = ink.id, seed = 7L, smoothing = 0f, screenPerDoc = 1f, colorArgb = 0xFF000000.toInt(),
                samples = List(12) { PenSample((if (across) 200f else 90f) + it * 20f, y + (it % 3) * 6f, it * 10.0, 0.8f, 0f, 0f) }))
        fun add(l: AddressedStroke) = engine.editLines(LineEdit.Add(listOf(l), mapOf(ink.id to ink)))
        fun lines() = engine.lineSnapshot().planes.flatMap { (p, rs) -> rs.map { AddressedStroke(p.address(it.id), it) } }
        fun both(work: () -> Unit): Pair<ByteArray, ByteArray> {
            load(false); work(); val plain = picture()
            load(true); work(); check(engine.tileBoardId == "board") { "tiling went off" }
            return plain to picture()
        }
        fun stroke(x: Float, y: Float) {
            engine.beginStroke("L", 0xFF000000.toInt(), 1f, Accumulate.BUILD_UP, StrokeBlend.NORMAL, TipShape(hardness = 1f))
            engine.addDabs(listOf(Dab(x = x, y = y, radius = 20f, flow = 1f)))
            engine.endStroke()
        }
        try {
            engine.init()
            GLES30.glGenTextures(1, names, 0); GLES30.glGenFramebuffers(1, names, 1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, names[0])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, W, H)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, names[1])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, names[0], 0)
            row("pasted") { val (a, b) = both { add(line("a", 120f)); add(line("b", 200f, across = true)) }; same(a, b, "pasted") }
            row("copied") {
                load(false); add(line("a", 120f)); add(line("b", 200f)); engine.setTileBoard("board")
                val request = checkNotNull(LineCopyRequest.capture(engine.lineSnapshot(), lines(), Long.MAX_VALUE))
                val made = engine.prepareLineCopy(request, Long.MAX_VALUE)
                check(made is LineCopyResult.Ready && made.payload.entries.size == 2) { "$made ${(made as? LineCopyResult.Refused)?.message}" }
            }
            row("moved, deleted and undone") {
                val (a, b) = both { add(line("a", 120f)); add(line("b", 200f))
                    val was = lines().first { it.record.id == "a" }.record
                    engine.editLines(LineEdit.Replace(listOf(line("a", 160f).let { it.copy(record = it.record.copy(seq = was.seq)) })))
                    engine.editLines(LineEdit.Delete(setOf(LineAddress("L", "cel", "b")))) }
                same(a, b, "changed")
                val after = b; val depth = engine.undo.undoDepth
                repeat(depth) { check(engine.undoStep()) }
                check(lines().isEmpty() && picture().all { it.toInt() and 255 == 255 }) { "undo left something" }
                repeat(depth) { check(engine.redoStep()) }
                same(after, picture(), "redo")
            }
            row("painted over, round the edge") {
                load(true); add(line("a", 120f)); val before = picture()
                stroke(tile.x + tile.w - 4f, 250f)
                val painted = picture()
                check(red(painted, tile.x + tile.w - 8, 250) < 40) { "no paint where the pen was" }
                check(red(painted, tile.x + 6, 250) < 40) { "it did not come round the edge" }
                check(red(painted, tile.x + tile.w + 6, 250) > 215) { "paint outside the tile" }
                // Its place among the lines is kept: the line underneath goes, the paint stays.
                engine.editLines(LineEdit.Delete(setOf(LineAddress("L", "cel", "a"))))
                val alone = picture()
                check(red(alone, tile.x + 6, 250) < 40 && red(alone, tile.x + tile.w + 6, 250) > 215 && red(alone, 150, 126) > 215) { "the paint did not keep its place" }
                check(engine.undoStep()); same(painted, picture(), "the line back")
                check(engine.undoStep()); same(before, picture(), "the stroke taken back")
            }
        } catch (e: Throwable) {
            failed++; report.put("error", e.toString())
        } finally {
            GLES30.glDeleteFramebuffers(1, names, 1); GLES30.glDeleteTextures(1, names, 0)
            try { engine.release() } catch (e: Throwable) { failed++; report.put("cleanupError", e.toString()) }
        }
        return report.put("ran", ran).put("failed", failed).put("passed", failed == 0 && ran > 0)
    }
}
