package cc.joycreator.joybrush.androidkit.gl

import android.content.Context
import android.content.pm.ApplicationInfo
import android.opengl.GLES30
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.paint.Tiles
import org.json.JSONObject

/**
 * SEL-g phone proof (debug only, a DISPOSABLE engine the caller creates and releases on its GL thread).
 *
 * A layer with an animation clip over part of one tile: the tile is shared by the canvas's own cel and the clip's frame
 * cel. Paint covers the whole tile. A paint lift takes two strips away (one inside the clip, one outside it). While the
 * lift is up the screen must show BOTH strips empty and the rest still painted, in each cel's own rectangles; ending the
 * lift puts every pixel back, and nothing reaches undo. Before SEL-g the region layer set nothing aside, so the strip
 * inside the clip stayed painted under the float.
 */
internal object PaintLiftRegionProbe {
    private const val S = Tiles.SIZE
    private val red = 0xFF.toByte()

    fun run(context: Context, engine: GlPaintEngine, layerId: String): JSONObject {
        val report = JSONObject().put("probe", "paintLiftRegion")
        var phase = "admission"
        var serial = 0
        fun fresh() = "lift-probe-${++serial}"
        fun checkGl(label: String) = check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "$label GL error" }
        try {
            require(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { "Paint lift probe is debug only" }
            require(engine.ready && engine.layerIds() == listOf(layerId) && engine.boardDocument == null)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)

            phase = "board_setup"
            val base = JbDocument(id = "lift-probe-doc", name = "Disposable lift probe",
                boards = listOf(Board("lift-probe-root", "Root", BoardKind.CANVAS, RectPx(-512, -512, 2048, 2048))),
                layers = listOf(Layer(layerId, "Probe", LayerKind.PAINT, cels = listOf(Cel("lift-probe-shared")))),
                activeLayerId = layerId)
            engine.setBoardDocument(base)
            // The clip owns the top-left 128 x 128 of tile (0,0); the canvas's own cel owns the rest of it.
            engine.applyBoardChange(RegionDocumentOps.create(base, "Clip", RectPx(0, 0, 128, 128), ::fresh))
            checkGl(phase)

            phase = "paint_whole_tile"
            val key = Tiles.key(0, 0)
            val full = ByteArray(S * S * 4).also { b -> for (i in 0 until S * S) { b[i * 4] = red; b[i * 4 + 3] = red } }
            check(engine.replaceTiles(layerId, mapOf(key to full)) > 0) { "Painting the tile wrote nothing" }
            val depth = engine.undo.undoDepth
            val painted = checkNotNull(engine.readTile(layerId, key))
            fun alpha(t: ByteArray, x: Int, y: Int) = t[(y * S + x) * 4 + 3].toInt() and 0xFF
            val inClip = 32 to 32; val outClip = 176 to 32; val keptIn = 100 to 100; val keptOut = 220 to 220
            for ((x, y) in listOf(inClip, outClip, keptIn, keptOut)) check(alpha(painted, x, y) == 255) { "Paint missing at $x,$y" }

            phase = "lift_shows_the_hole"
            // What the layer shows without the float: the tile less two strips, x 16..47 (in the clip) and x 160..191 (out).
            val without = full.copyOf().also { b ->
                for (y in 0 until S) for (x in (16 until 48) + (160 until 192)) { val i = (y * S + x) * 4; b[i] = 0; b[i + 3] = 0 }
            }
            val floating = ByteArray(S * S * 4).also { b ->
                for (y in 0 until S) for (x in (16 until 48) + (160 until 192)) { val i = (y * S + x) * 4; b[i] = red; b[i + 3] = red }
            }
            engine.beginPaintLift(layerId, mapOf(key to without), mapOf(key to floating))
            val shown = checkNotNull(engine.readShownTileForProof(layerId, key)) { "The lifted tile shows nothing at all" }
            val seen = JSONObject().put("inClipStrip", alpha(shown, inClip.first, inClip.second))
                .put("outsideClipStrip", alpha(shown, outClip.first, outClip.second))
                .put("keptInClip", alpha(shown, keptIn.first, keptIn.second))
                .put("keptOutsideClip", alpha(shown, keptOut.first, keptOut.second))
            report.put("whileLifted", seen)
            check(seen.getInt("inClipStrip") == 0) { "The paint stays under the float inside the clip (SEL-g)" }
            check(seen.getInt("outsideClipStrip") == 0) { "The paint stays under the float outside the clip" }
            check(seen.getInt("keptInClip") == 255 && seen.getInt("keptOutsideClip") == 255) { "The lift hid paint it did not take" }
            checkGl(phase)

            phase = "end_puts_back"
            engine.endLift()
            val back = checkNotNull(engine.readTile(layerId, key))
            check(back.contentEquals(painted)) { "Ending the lift did not put every pixel back" }
            check(engine.undo.undoDepth == depth) { "Showing a lift reached undo" }
            checkGl(phase)
            report.put("passed", true)
        } catch (e: Throwable) {
            report.put("passed", false).put("phase", phase).put("failure", e.message ?: e.javaClass.simpleName)
        }
        return report
    }
}
