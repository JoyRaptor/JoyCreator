package cc.joycreator.joybrush.androidkit.gl

import android.content.Context
import android.content.pm.ApplicationInfo
import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.anim.FrameTweenToggle
import cc.joycreator.joybrush.core.anim.PlaybackClock
import cc.joycreator.joybrush.core.anim.TweenPlayback
import cc.joycreator.joybrush.core.anim.TweenScene
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import org.json.JSONArray
import org.json.JSONObject

/**
 * TWEEN-LIVE phone proof (debug only). The caller creates, initializes and finally releases a DISPOSABLE engine on its
 * GL thread; never an owner drawing.
 *
 * A line in frame A, a duplicate frame B where it has moved, A tweening into B. While "playing", the in-between the
 * screen shows (and the one export reads) must equal, exact RGBA8, frame A with that line REALLY edited to its tweened
 * self, and playing must leave the document, the lines and undo untouched and free every texture on stop.
 */
internal object TweenProbe {
    private val rect = RectPx(0, 0, 640, 384)

    fun run(context: Context, engine: GlPaintEngine, layerId: String): JSONObject {
        val report = JSONObject().put("probe", "tweenLive")
            .put("scope", "Disposable ordinary Ink: on-screen and export in-between vs a real edit, loop reuse, hide, stop frees, no document/line/undo change; no watercolour, captured or play-all proof")
        val rows = JSONArray()
        var phase = "admission"
        var serial = 0
        fun fresh() = "tween-probe-${++serial}"
        fun checkGl(label: String) = check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "$label GL error" }
        try {
            require(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { "Tween probe is debug only" }
            require(engine.ready && engine.layerIds() == listOf(layerId) && engine.boardDocument == null)
            require(!engine.undo.canUndo && engine.nativeLines.itemPlanes().isEmpty()) { "Needs a fresh disposable engine" }
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
            checkGl("admission")

            phase = "board_setup"
            val base = JbDocument(id = "tween-probe-doc", name = "Disposable tween probe",
                boards = listOf(Board("tween-probe-root", "Root", BoardKind.CANVAS, RectPx(-512, -512, 2048, 2048))),
                layers = listOf(Layer(layerId, "Probe", LayerKind.PAINT, cels = listOf(Cel("tween-probe-shared")))),
                activeLayerId = layerId)
            engine.setBoardDocument(base)
            engine.applyBoardChange(RegionDocumentOps.create(base, "Tween", rect, ::fresh))
            val created = checkNotNull(engine.boardDocument)
            val boardId = created.boards.single { it.kind == BoardKind.ANIMATION }.id
            val frameA = created.boards.single { it.id == boardId }.currentFrameId!!
            val celA = created.layers.single().regions.single().frameCel.getValue(frameA)

            phase = "line_in_a"
            val preset = BrushPreset(id = "tween-probe-ink", name = "Probe Ink", size = Param(19f),
                opacity = Param(1f), flow = Param(1f), smoothing = 0f)
            val line = StrokeRecord(id = "tween-probe-line", brushId = preset.id, seed = 4711L, smoothing = 0f,
                screenPerDoc = 1f, colorArgb = 0xFFB52666.toInt(), samples = listOf(
                    PenSample(40f, 60f, 0.0, 0.9f, 0.2f, -0.4f), PenSample(120f, 150f, 12.0, 0.7f, 0.25f, -0.2f),
                    PenSample(200f, 110f, 24.0, 1f, 0.1f, 0.2f), PenSample(250f, 300f, 40.0, 0.6f, 0.3f, 0.4f)))
            engine.editLines(LineEdit.Add(listOf(AddressedStroke(LineAddress(layerId, celA, line.id), line)),
                mapOf(preset.id to preset)))

            phase = "duplicate_and_move_in_b"
            val dup = RegionDocumentOps.addFrame(checkNotNull(engine.boardDocument), boardId, NewFrame.DUPLICATE, ::fresh)
            engine.applyBoardChange(dup)
            val afterDup = checkNotNull(engine.boardDocument)
            val frameB = afterDup.boards.single { it.id == boardId }.frames.single { it.id != frameA }.id
            val celB = afterDup.layers.single().regions.single().frameCel.getValue(frameB)
            val inB = checkNotNull(engine.nativeLines.record(LinePlane(layerId, celB), line.id))
            // Moved far right and a little down: the in-between crosses tiles neither end touches.
            val moved = inB.copy(samples = inB.samples.map { it.copy(x = it.x + 330f, y = it.y + 40f) })
            engine.editLines(LineEdit.Replace(listOf(AddressedStroke(LineAddress(layerId, celB, line.id), moved))))

            phase = "tween_on"
            val toggled = FrameTweenToggle.toggle(checkNotNull(engine.boardDocument), boardId, frameA)
            check(toggled.turnedOn && toggled.heldLonger)
            engine.applyBoardChange(RegionChange(RegionDocumentOps.setHold(toggled.doc, boardId, frameA, 4)))
            val doc = checkNotNull(engine.boardDocument)
            val board = doc.boards.single { it.id == boardId }
            check(board.frames.first().tween && board.frames.first().holdFrames == 4)

            val depth = engine.undo.undoDepth
            val linesA = engine.nativeLines.lines(LinePlane(layerId, celA)).toList()
            val linesB = engine.nativeLines.lines(LinePlane(layerId, celB)).toList()
            val revision = engine.nativeLines.revision
            val baseline = engine.tweenHeldTextures
            check(baseline == 0)
            fun untouched(label: String) {
                check(engine.boardDocument == doc && engine.undo.undoDepth == depth) { "$label changed the document or undo" }
                check(engine.nativeLines.lines(LinePlane(layerId, celA)) == linesA &&
                    engine.nativeLines.lines(LinePlane(layerId, celB)) == linesB &&
                    engine.nativeLines.revision == revision) { "$label changed the lines" }
            }

            val clock = PlaybackClock(board)
            fun stepAt(tick: Int) = TweenPlayback.step(listOf(board to clock), tick * (1000.0 / board.fps) + 1.0)
            val half = stepAt(2)
            val sample = checkNotNull(half.tweens[boardId]) { "Tick 2 of a 4-tick tween carries no in-between" }
            check(sample.fraction == 0.5 && sample.nextFrameId == frameB && half.frames[boardId] == frameA)
            val tweened = TweenScene.buildLive(doc, boardId, sample,
                lines = { l, c -> engine.nativeLines.lines(LinePlane(l, c)) }, brush = engine.nativeLines::brush)
                .layers.single().records.single()
            check(tweened != linesA.single()) { "The in-between equals frame A" }
            val keys = sortedSetOf<Long>().apply {
                addAll(engine.celTileKeys(layerId, celA))
                addAll(FrameDuplicatePixels.halo(engine.nativeLines.estimate(tweened, preset) +
                    engine.nativeLines.estimate(linesA.single(), preset)))
            }
            val plainA = keys.associateWith { engine.readCelTile(layerId, celA, it) }

            phase = "play_half"
            engine.setFramePreviews(half.frames)
            val said = engine.setTweenPreviews(half.tweens)
            check(said.isEmpty()) { "Refused: $said" }
            val shown = keys.associateWith { engine.readShownTile(layerId, celA, it) }
            val heldWhileShown = engine.tweenHeldTextures
            check(heldWhileShown > 0) { "Nothing was rendered for the in-between" }
            val shownChanged = keys.count { !FrameDuplicatePixels.same(plainA[it], shown[it]) }
            check(shownChanged > 0) { "The screen showed frame A unchanged" }
            untouched(phase); checkGl(phase)
            rows.put(JSONObject().put("phase", phase).put("tiles", keys.size).put("changedTiles", shownChanged)
                .put("heldTextures", heldWhileShown))

            phase = "export_reads_the_same"
            val export = engine.tweenExportTiles(boardId, board.frames, sample)
            check(export.isNotEmpty())
            for ((at, bytes) in export) {
                check(at.first == layerId && at.second == celA) { "Export redrew a tile outside frame A" }
                check(FrameDuplicatePixels.same(bytes, shown[at.third])) {
                    "Export differs from the screen at (${Tiles.tx(at.third)},${Tiles.ty(at.third)})"
                }
            }
            check(engine.tweenHeldTextures == heldWhileShown) { "Export kept textures" }
            untouched(phase); checkGl(phase)
            rows.put(JSONObject().put("phase", phase).put("exportTiles", export.size))

            phase = "plain_tick_hides_and_loop_reuses"
            val plain = stepAt(0)
            check(plain.tweens.isEmpty() && plain.frames[boardId] == frameA)
            engine.setFramePreviews(plain.frames); engine.setTweenPreviews(plain.tweens)
            for (k in keys) check(FrameDuplicatePixels.same(plainA[k], engine.readShownTile(layerId, celA, k))) {
                "A plain tick still showed the in-between at (${Tiles.tx(k)},${Tiles.ty(k)})"
            }
            check(engine.tweenHeldTextures == heldWhileShown) { "The next loop's in-between was freed" }
            val rendersBefore = engine.tweenRenders
            engine.setFramePreviews(half.frames); engine.setTweenPreviews(half.tweens)
            check(engine.tweenRenders == rendersBefore && engine.tweenHeldTextures == heldWhileShown) {
                "The loop drew a kept in-between again (renders ${engine.tweenRenders - rendersBefore}, held ${engine.tweenHeldTextures} of $heldWhileShown, dropped because: ${engine.tweenLastReset.ifEmpty { "not dropped" }})"
            }
            for (k in keys) check(FrameDuplicatePixels.same(shown[k], engine.readShownTile(layerId, celA, k))) {
                "The reused in-between differs at (${Tiles.tx(k)},${Tiles.ty(k)})"
            }
            val quarter = stepAt(1)
            check(quarter.tweens[boardId]?.fraction == 0.25) { "Tick 1 is not a quarter: ${quarter.tweens[boardId]}" }
            engine.setFramePreviews(quarter.frames)
            val saidQuarter = engine.setTweenPreviews(quarter.tweens)
            check(saidQuarter.isEmpty()) { "The quarter in-between was refused: $saidQuarter" }
            val quarterChanged = keys.count { !FrameDuplicatePixels.same(plainA[it], engine.readShownTile(layerId, celA, it)) }
            check(engine.tweenHeldTextures > heldWhileShown) {
                "A second in-between was not kept (held ${engine.tweenHeldTextures}, quarter changed $quarterChanged tiles)"
            }
            untouched(phase); checkGl(phase)
            rows.put(JSONObject().put("phase", phase).put("heldAfterTwo", engine.tweenHeldTextures))

            phase = "stop_frees"
            engine.setFramePreviews(emptyMap())
            check(engine.tweenHeldTextures == 0) { "Stop left ${engine.tweenHeldTextures} textures" }
            for (k in keys) check(FrameDuplicatePixels.same(plainA[k], engine.readCelTile(layerId, celA, k)))
            untouched(phase); checkGl(phase)

            phase = "real_edit_oracle"
            engine.editLines(LineEdit.Replace(listOf(AddressedStroke(LineAddress(layerId, celA, line.id), tweened))))
            var mismatched = 0
            for (k in keys) if (!FrameDuplicatePixels.same(engine.readCelTile(layerId, celA, k), shown[k])) mismatched++
            check(mismatched == 0) { "The in-between differs from a real edit on $mismatched of ${keys.size} tiles" }
            check(engine.undoStep() && engine.boardDocument == doc)
            for (k in keys) check(FrameDuplicatePixels.same(plainA[k], engine.readCelTile(layerId, celA, k))) { "Undo did not restore A" }
            checkGl(phase)
            rows.put(JSONObject().put("phase", phase).put("exactRgba8", true).put("comparedTiles", keys.size))
            report.put("passed", true).put("phase", "complete")
        } catch (failure: Throwable) {
            report.put("passed", false).put("phase", phase)
                .put("failure", failure.javaClass.simpleName + ": " + (failure.message ?: "no message"))
        }
        return report.put("checks", rows)
    }
}
