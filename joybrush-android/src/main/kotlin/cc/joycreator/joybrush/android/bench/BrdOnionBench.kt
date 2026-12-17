package cc.joycreator.joybrush.android.bench

import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.android.board.BoardRuntimeController
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import org.json.JSONObject
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * BRD (K / K10 / G7a visuals): a fresh drawing with ONE animation board of three frames, a different shape painted in each
 * (circle, square, triangle) with [JbCanvasView.drawStrokeAsPen], which puts the saved pen-seen state back as it found it, so
 * no preference is changed and a finger-pans phone still paints. Ends on frame 3 with the board selected, then holds
 * (`jb_hold_ms`) so a phone script can walk the onion and the chrome and take screenshots. Logs one
 * `{"brdOnion":…,"pass":…}` line. Never saves; debug bench only.
 */
class BrdOnionBench(private val canvas: JbCanvasView, private val clips: BoardRuntimeController?, private val holdMs: Long,
                    private val finished: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private var boardId = ""
    private var rect = RectPx(0, 0, 1, 1)
    private val report = JSONObject()
    private var failed = false

    private fun fail(why: String) { failed = true; report.put("error", why); Log.w(TAG, "brdOnion: $why") }

    private fun board() = canvas.boardDocument?.boards?.firstOrNull { it.id == boardId }

    fun start() {
        if (!canvas.surfaceReady || canvas.width == 0) { ui.postDelayed({ start() }, 200); return }
        canvas.benchFreshDrawing {
            val side = max(64, min(canvas.pageWidth, canvas.pageHeight) / 2)
            rect = RectPx((canvas.pageWidth - side) / 2, (canvas.pageHeight - side) / 2, side, side)
            canvas.editBoards { d -> RegionDocumentOps.create(d, "Onion", rect) { UUID.randomUUID().toString() } }
            ui.postDelayed({ afterCreate() }, 900)
        }
    }

    private fun afterCreate() {
        val b = canvas.boardDocument?.boards?.firstOrNull { it.kind == BoardKind.ANIMATION }
        if (b == null) { fail("no animation board after create"); return finish() }
        boardId = b.id
        paintFrame(0)
    }

    /** Paint shape [n] on the current frame, then add a blank frame and move on (or finish after the third). */
    private fun paintFrame(n: Int) {
        val r = rect.w * 0.30f
        val ok = canvas.drawStrokeAsPen(BrdOnionShapes.shape(n, rect.x + rect.w / 2f, rect.y + rect.h / 2f, r))
        report.put("stroke${n + 1}", ok)
        if (!ok) fail("the ${BrdOnionShapes.names[n]} stroke did not start")
        ui.postDelayed({
            if (n == 2) { selectFrames(); return@postDelayed }
            canvas.editBoards { d -> RegionDocumentOps.addFrame(d, boardId, NewFrame.BLANK) { UUID.randomUUID().toString() } }
            ui.postDelayed({
                val b = board()
                val next = b?.frames?.getOrNull(n + 1)
                if (b == null || next == null) { fail("frame ${n + 2} was not added"); return@postDelayed finish() }
                canvas.selectBoardFrame(b.id, next.id)
                ui.postDelayed({ paintFrame(n + 1) }, 700)
            }, 700)
        }, 900)
    }

    private fun selectFrames() {
        val b = board()
        report.put("frames", b?.frames?.size ?: 0)
        if ((b?.frames?.size ?: 0) != 3) fail("expected 3 frames, found ${b?.frames?.size}")
        sceneLayer()
    }

    /**
     * G7a / held step: a second layer with one wide bar that runs well past both sides of the board, set "same on every
     * frame" (held). With the board selected its layer thumbnail must show only the part inside the board; with no board
     * selected the whole page. A failed step is reported, never fatal to the onion run.
     */
    private fun sceneLayer() {
        try {
            if (!canvas.addLayer()) throw IllegalStateException("no room for a second layer")
            val y = rect.y + rect.h * 0.82f
            val ok = canvas.drawStrokeAsPen(BrdOnionShapes.bar(canvas.pageWidth * 0.06f, canvas.pageWidth * 0.94f, y))
            report.put("sceneBar", ok)
            val layerId = canvas.activeLayerId
            ui.postDelayed({
                try {
                    canvas.editBoards { d -> RegionDocumentOps.setHeld(d, boardId, layerId, true) }
                    report.put("held", true)
                } catch (e: Exception) { report.put("held", false); report.put("heldWhy", e.message ?: e.toString()) }
                ui.postDelayed({ clips?.select(boardId); ui.postDelayed({ finish() }, 900) }, 900)
            }, 900)
        } catch (e: Exception) {
            report.put("sceneBar", false); report.put("sceneWhy", e.message ?: e.toString())
            clips?.select(boardId); ui.postDelayed({ finish() }, 900)
        }
    }

    private fun finish() {
        report.put("pass", !failed)
        Log.i(TAG, JSONObject().put("brdOnion", report).put("pass", !failed).toString())
        if (holdMs > 0) { Log.i(TAG, "hold $holdMs"); ui.postDelayed({ Log.i(TAG, "done"); finished() }, holdMs) }
        else { Log.i(TAG, "done"); finished() }
    }

    private companion object { const val TAG = BenchRunner.TAG }
}
