package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.gl.MEDIA_LOOK
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.media.MediaSample
import cc.joycreator.joybrush.core.media.MediaStores
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.SelectionMask
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * SEL-i: realistic paint (pencil, watercolour, oil) kept inside a paint selection, on the REAL host (debug bench only). A
 * fresh probe-owned [GlPaintEngine] and [MediaCanvas], wired as the app wires them, paint with the app's own calls and a
 * synthetic clock:
 *
 *  A free stroke across many tiles, left until its water has stopped; then a soft-edged round selection over part of it
 *  ([GlPaintEngine.paintClip], as the canvas sets it at pen-down) and stroke B across the selection's edge, left until its
 *  water has stopped too; then one undo.
 *
 * Passes when, after B, every look pixel and every stored value (paint, paper, water, ground) where the selection covers
 * nothing is exactly what it was before B; B changed pixels inside; and one undo puts every tile back exactly as before B.
 * Run in the phone-sized atlas and squeezed into [tight] slots, so tiles leave and come back during the stroke. GL error 0.
 *
 * GL thread. The user's canvas is not touched; the process-wide atlas switch is put back.
 */
internal object MediaClipProbe {
    private const val LAYER = "clip-probe"
    private const val FRAME_MS = 16L
    private const val SAMPLES_PER_FRAME = 5
    private const val SETTLE_FRAMES = 4000
    private const val ZERO = "zero"
    private const val ZERO_BYTE: Byte = 0
    /** The selection: a disc over the middle of stroke B, with a soft edge [SOFT] px wide (a feathered lasso). */
    private const val CX = 450.0
    private const val CY = 150.0
    private const val R = 300.0
    private const val SOFT = 24.0

    fun probe(paper: Paper, preset: BrushPreset, memory: () -> Pair<Long, Long>, tight: Pair<Int, Int>): String {
        val report = JSONObject().put("probe", "mediaClip").put("renderer", GLES30.glGetString(GLES30.GL_RENDERER))
            .put("brush", preset.id).put("medium", preset.media?.medium)
        val atlasBefore = MediaAtlasGl.enabled
        val runs = JSONArray()
        var pass = true
        try {
            MediaAtlasGl.enabled = true
            for (grid in listOf(null, tight)) {
                val o = try { run(paper, preset, memory, grid) } catch (e: Throwable) {
                    JSONObject().put("pass", false).put("error", e.toString())
                        .put("at", e.stackTrace.take(8).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" })
                }
                o.put("grid", grid?.let { "${it.first}x${it.second}" } ?: "phone")
                if (!o.optBoolean("pass")) pass = false
                runs.put(o)
            }
        } finally { MediaAtlasGl.enabled = atlasBefore }
        val glError = GLES30.glGetError()
        return report.put("runs", runs).put("glError", glError).put("pass", pass && glError == GLES30.GL_NO_ERROR).toString()
    }

    /** The probe's selection: coverage 255 inside R - SOFT, falling to 0 at R. */
    fun mask(): SelectionMask {
        val x0 = (CX - R).toInt() - 1; val y0 = (CY - R).toInt() - 1
        val side = (2 * R).toInt() + 3
        val bytes = ByteArray(side * side)
        for (row in 0 until side) for (col in 0 until side) {
            val d = hypot(x0 + col + 0.5 - CX, y0 + row + 0.5 - CY)
            val c = ((R - d) / SOFT).coerceIn(0.0, 1.0)
            bytes[row * side + col] = (c * 255.0 + 0.5).toInt().toByte()
        }
        return SelectionMask.fromMask(side, side, bytes, x0, y0)
    }

    private fun run(paper: Paper, preset: BrushPreset, memory: () -> Pair<Long, Long>, grid: Pair<Int, Int>?): JSONObject {
        val engine = GlPaintEngine()
        val canvas = MediaCanvas(engine, memory)
        val o = JSONObject()
        val warnings = ArrayList<String>()
        try {
            engine.init()
            engine.onMediaRestored = { layer, plane, keys -> canvas.restored(layer, plane, keys) }
            engine.onLookWritten = { layer, plane, keys -> canvas.lookWritten(layer, plane, keys) }
            engine.onMediaWarning = { warnings += it }
            engine.setDocumentPaper(paper)
            engine.addLayer(LAYER)
            canvas.slotGrid = grid
            var now = 1_000L
            var settleFrames = 0
            /** Frames until nothing wants another (the water has stopped, a wash has printed). */
            fun settle() { var n = 0; while (n < SETTLE_FRAMES) { now += FRAME_MS; n++; if (!canvas.frame(now)) break }; settleFrames = n }
            fun stroke(i: Int, colour: Int) {
                val pts = path(i)
                canvas.begin(LAYER, preset, colour, null, pts[0].x, pts[0].y, now)?.let { throw IllegalStateException("refused: $it") }
                for (chunk in pts.chunked(SAMPLES_PER_FRAME)) { canvas.addSamples(chunk); now += FRAME_MS; canvas.frame(now) }
                canvas.end()
                settle()
                // A wash on the wet sheet goes into the layer once dry (a print hold later); here at once, as a save would.
                if (canvas.sheetHolding) { canvas.settleSheet(); settle() }
            }
            val clip = mask()

            stroke(0, 0xFFE8C21E.toInt())
            o.put("settleA", settleFrames)
            val before = snapshot(engine, clip)
            engine.paintClip = clip
            stroke(1, 0xFF2F7D3A.toInt())
            o.put("settleB", settleFrames).put("clippedAtEnd", engine.mediaClipped)
            val after = snapshot(engine, clip)
            engine.paintClip = null
            canvas.settleOwed()
            check(engine.undoStep()) { "nothing to undo" }
            settle()
            var undone = snapshot(engine, clip)
            // The wet sheet's history: its print is its own step after the stroke that laid it (WetSheet.print).
            var undos = 1
            if ((before.keys + undone.keys).any { (before[it]?.sha ?: ZERO) != (undone[it]?.sha ?: ZERO) } && engine.undoStep()) {
                undos = 2; settle(); undone = snapshot(engine, clip)
            }
            o.put("undoSteps", undos)
            canvas.releaseWindow()

            // Outside: every byte where the selection covers nothing, look and every store.
            var outsideChanged = 0L
            var insideChanged = 0L
            val bad = JSONArray()
            for (k in (before.keys + after.keys).sortedWith(compareBy({ it.store }, { it.key }))) {
                val b = before[k]; val a = after[k]
                val d = diff(k, b, a, clip)
                outsideChanged += d.first; insideChanged += d.second
                if (d.first > 0 && bad.length() < 8) bad.put("${k.store} ${k.key shr 32},${k.key.toInt()}: ${d.first} px")
            }
            val undoBad = (before.keys + undone.keys).filter { (before[it]?.sha ?: ZERO) != (undone[it]?.sha ?: ZERO) }
            o.put("outsideChangedPx", outsideChanged).put("insideChangedPx", insideChanged).put("outsideFirst", bad)
                .put("undoDifferingTiles", undoBad.size)
                .put("undoFirst", undoBad.take(8).joinToString(" ") { "${it.store} ${it.key shr 32},${it.key.toInt()}" })
                .put("tiles", after.keys.count { it.store == MEDIA_LOOK })
                .put("warnings", warnings.take(6).joinToString(" | "))
            o.put("pass", outsideChanged == 0L && insideChanged > 0L && undoBad.isEmpty())
        } finally {
            runCatching { canvas.release() }
            if (engine.ready) runCatching { engine.release() }
        }
        return o
    }

    private data class At(val store: String, val key: Long)
    /** A tile's bytes are kept only where the selection's edge crosses it (needed pixel by pixel); elsewhere its hash. */
    private class Shot(val sha: String, val bytes: ByteArray?)

    private fun snapshot(engine: GlPaintEngine, clip: SelectionMask): Map<At, Shot> {
        val out = HashMap<At, Shot>()
        val stores = listOf(MEDIA_LOOK) + MediaStores.PAYLOAD
        for (store in stores) {
            val keys = if (store == MEDIA_LOOK) engine.tileKeys(LAYER) else engine.mediaTileKeys(LAYER, store)
            for (k in keys) {
                val b = (if (store == MEDIA_LOOK) engine.readTile(LAYER, k) else engine.readMediaTile(LAYER, store, k)) ?: continue
                val s = sha(b)
                if (s == ZERO) continue
                out[At(store, k)] = Shot(s, if (k in clip.tileKeys) b else null)
            }
        }
        return out
    }

    /** Pixels changed (outside the selection, inside it) between two shots of one tile; a missing tile is all zero. */
    private fun diff(at: At, b: Shot?, a: Shot?, clip: SelectionMask): Pair<Long, Long> {
        if ((b?.sha ?: ZERO) == (a?.sha ?: ZERO)) return 0L to 0L
        val sel = clip.tile(at.key)
        val n = Tiles.SIZE * Tiles.SIZE
        if (sel == null) return n.toLong() to 0L     // a tile the selection does not reach changed: counted whole, outside
        val bb = b?.bytes; val ab = a?.bytes
        val size = (bb ?: ab)!!.size
        val px = size / n
        var outside = 0L; var inside = 0L
        for (i in 0 until n) {
            var same = true
            for (c in 0 until px) {
                val o = i * px + c
                if ((bb?.get(o) ?: ZERO_BYTE) != (ab?.get(o) ?: ZERO_BYTE)) { same = false; break }
            }
            if (same) continue
            if ((sel[i].toInt() and 0xFF) == 0) outside++ else inside++
        }
        return outside to inside
    }

    /** Stroke [i]: A long and wavy across many tiles; B across the selection and out of it on both sides. */
    private fun path(i: Int): List<MediaSample> {
        val n = 320
        val (x0, y0, dx, dy) = when (i) { 0 -> listOf(-600.0, -300.0, 1900.0, 700.0); else -> listOf(1300.0, -500.0, -1700.0, 1300.0) }
        return List(n) { k ->
            val t = k / (n - 1.0)
            MediaSample(x0 + dx * t, y0 + dy * t + 180 * sin(2 * PI * t * 1.5 + i), 0.35 + 0.5 * abs(sin(3 * PI * t)), 0.6, 0.4 + t, k * 8.0)
        }
    }

    private fun sha(b: ByteArray): String = if (b.all { it.toInt() == 0 }) ZERO
        else MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
