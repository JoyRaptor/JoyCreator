package cc.joycreator.joybrush.androidkit.gl

import android.content.Context
import android.content.pm.ApplicationInfo
import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.io.BoardExport
import cc.joycreator.joybrush.androidkit.io.BoardExportRequest
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.io.SceneTweenTiles
import cc.joycreator.joybrush.androidkit.io.TweenExportRenderer
import cc.joycreator.joybrush.core.anim.TweenFrameSample
import cc.joycreator.joybrush.core.chrome.BoardExportLayout as ExportLayout
import cc.joycreator.joybrush.core.export.AnimExport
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
                "The loop drew a kept in-between again (renders ${engine.tweenRenders - rendersBefore}, held ${engine.tweenHeldTextures}, dropped because: ${engine.tweenLastReset.ifEmpty { "not dropped" }})"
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

            phase = "export_files_carry_in_betweens"
            // The app's own export path (BoardExport.stage with the TweenExportRenderer, as BoardExportCoordinator calls
            // it): GIF, PNG frames and sprite sheet of the clip must each hold every in-between tick, drawn by the engine.
            val heldBeforeExport = engine.tweenHeldTextures
            val layer = doc.layers.single()
            val celTiles = LinkedHashMap<Triple<String, String, String>, ByteArray>()
            val cels = layer.cels.map { cel ->
                val names = ArrayList<String>()
                for (k in engine.celTileKeys(layerId, cel.id)) engine.readCelTile(layerId, cel.id, k)?.let { bytes ->
                    val name = DocOps.key(Tiles.tx(k), Tiles.ty(k))
                    celTiles[Triple(layerId, cel.id, name)] = bytes; names += name
                }
                cel.copy(tiles = names)
            }
            val contents = JbContents(doc.copy(layers = listOf(layer.copy(cels = cels))), celTiles, emptyMap())
            val exposures = AnimExport.plan(board, "probe").frameCount
            check(exposures == 5) { "A 4-tick tween and a 1-tick frame make $exposures exposures, not 5" }
            val pixelsByFormat = LinkedHashMap<String, Map<Long, ByteArray>>()
            val fileCounts = JSONObject()
            var boardPngs: List<ByteArray> = emptyList()
            for (format in listOf(ExportLayout.Format.GIF, ExportLayout.Format.PNG_FRAMES, ExportLayout.Format.SPRITE_SHEET)) {
                val drawn = LinkedHashMap<Long, ByteArray>() // tick offset in frame A's hold to the exported picture
                val tweenTiles = TweenExportRenderer({ s ->
                    engine.tweenExportTiles(boardId, board.frames, s).entries.associate { (k, v) ->
                        Triple(k.first, k.second, DocOps.key(Tiles.tx(k.third), Tiles.ty(k.third))) to v }
                })
                val recording: (JbContents, TweenFrameSample, RectPx, Boolean) -> ByteArray =
                    { c, s, r, p -> tweenTiles(c, s, r, p).also { if (s.frameId == frameA) drawn[s.tickOffset] = it } }
                val request = BoardExportRequest(doc.id, boardId, BoardKind.ANIMATION, ExportLayout.Scope.ANIMATION, format,
                    null, null, null, board.frames.map { it.id }, emptyList(), false)
                BoardExport.stage(contents, request, context.cacheDir, tweenRenderer = recording).use { staged ->
                    val files = staged.files.map { it.file }
                    fileCounts.put(format.name, files.size)
                    check(drawn.keys == setOf(0L, 1L, 2L, 3L)) { "${format.label} drew frame A's ticks ${drawn.keys}, not 0-3" }
                    check(drawn.values.distinctBy { it.contentHashCode() }.size == 4) {
                        "${format.label}: an in-between equals frame A or another in-between"
                    }
                    when (format) {
                        ExportLayout.Format.GIF -> {
                            val pictures = gifImageCount(files.single().readBytes())
                            check(pictures == exposures) { "The GIF holds $pictures pictures, not $exposures" }
                        }
                        ExportLayout.Format.PNG_FRAMES -> {
                            val pngs = files.filter { it.name.endsWith(".png") }.sortedBy { it.name }
                            check(pngs.size == exposures) { "PNG frames wrote ${pngs.size} files, not $exposures" }
                            boardPngs = pngs.map { it.readBytes() }
                            check(pngs.take(4).map { it.readBytes().contentHashCode() }.distinct().size == 4) {
                                "A PNG in-between file equals frame A or another in-between"
                            }
                        }
                        else -> {
                            val sheet = files.single { it.name.endsWith(".png") }
                            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeFile(sheet.path, bounds)
                            check(bounds.outWidth.toLong() * bounds.outHeight >= exposures.toLong() * rect.w * rect.h) {
                                "The sprite sheet (${bounds.outWidth}x${bounds.outHeight}) cannot hold $exposures cells"
                            }
                            check(files.any { it.name.endsWith(".json") }) { "The sprite sheet has no sidecar" }
                        }
                    }
                }
                pixelsByFormat[format.name] = drawn
            }
            val formats = pixelsByFormat.values.toList()
            for (tick in 0L..3L) check(formats.all { it.getValue(tick).contentEquals(formats[0].getValue(tick)) }) {
                "Tick $tick differs between GIF, PNG frames and sprite sheet"
            }
            check(engine.tweenHeldTextures == heldBeforeExport) { "Export changed the kept in-betweens" }
            untouched(phase); checkGl(phase)
            rows.put(JSONObject().put("phase", phase).put("exposures", exposures).put("files", fileCounts)
                .put("inBetweensPerFormat", 3))

            phase = "play_all_export_carries_in_betweens"
            // TWN-c: Play all (the scene export, as BoardExportCoordinator.showScene asks for it) draws every clip's
            // in-betweens through the same engine readback; with one clip it must equal that clip's own PNG frames file
            // for file. A GIF keeps each in-between as its own picture.
            val sceneTiles: SceneTweenTiles = { b, s ->
                engine.tweenExportTiles(b, board.frames, s).entries.associate { (k, v) ->
                    Triple(k.first, k.second, DocOps.key(Tiles.tx(k.third), Tiles.ty(k.third))) to v }
            }
            val sceneCounts = JSONObject()
            for (format in listOf(ExportLayout.Format.PNG_FRAMES, ExportLayout.Format.GIF)) {
                val request = BoardExportRequest(doc.id, boardId, BoardKind.ANIMATION, ExportLayout.Scope.ANIMATION, format,
                    board.currentFrameId, null, null, board.frames.map { it.id }, emptyList(), false,
                    scene = true, sceneSignature = BoardExportRequest.sceneSignature(doc))
                BoardExport.stage(contents, request, context.cacheDir, tweenRenderer = null, sceneTweenTiles = sceneTiles).use { staged ->
                    val files = staged.files.map { it.file }
                    if (format == ExportLayout.Format.GIF) {
                        val pictures = gifImageCount(files.single().readBytes())
                        check(pictures == exposures) { "The Play all GIF holds $pictures pictures, not $exposures" }
                        sceneCounts.put("gifPictures", pictures)
                    } else {
                        val pngs = files.filter { it.name.endsWith(".png") }.sortedBy { it.name }.map { it.readBytes() }
                        check(pngs.size == exposures) { "Play all wrote ${pngs.size} PNG frames, not $exposures" }
                        check(pngs.take(4).map { it.contentHashCode() }.distinct().size == 4) { "A Play all in-between equals frame A or another" }
                        val differ = pngs.indices.filter { !pngs[it].contentEquals(boardPngs[it]) }
                        check(differ.isEmpty()) { "Play all frames $differ differ from the clip's own PNG frames export" }
                        sceneCounts.put("pngFrames", pngs.size)
                    }
                }
            }
            check(engine.tweenHeldTextures == heldBeforeExport) { "Play all export changed the kept in-betweens" }
            untouched(phase); checkGl(phase)
            rows.put(JSONObject().put("phase", phase).put("files", sceneCounts).put("sameAsClipExport", true))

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

    /** Pictures in a GIF: its image descriptors, found by walking the blocks (never by searching bytes). */
    private fun gifImageCount(gif: ByteArray): Int {
        fun u(i: Int) = gif[i].toInt() and 0xFF
        var at = 13
        if (u(10) and 0x80 != 0) at += 3 * (1 shl ((u(10) and 7) + 1))
        fun skipSubBlocks() { while (u(at) != 0) at += u(at) + 1; at++ }
        var images = 0
        while (at < gif.size) when (u(at)) {
            0x21 -> { at += 2; skipSubBlocks() }
            0x2C -> {
                images++
                val flags = u(at + 9); at += 10
                if (flags and 0x80 != 0) at += 3 * (1 shl ((flags and 7) + 1))
                at++ // LZW minimum code size
                skipSubBlocks()
            }
            0x3B -> return images
            else -> error("Bad GIF block ${u(at)} at $at")
        }
        error("The GIF has no trailer")
    }
}
