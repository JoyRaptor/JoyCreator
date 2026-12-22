package cc.joycreator.joybrush.android.handoff

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.io.CanvasPng
import cc.joycreator.joybrush.androidkit.io.ExportPicture
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.BoardNames
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.puppet.PuppetBoards
import cc.joycreator.joybrush.core.puppet.PuppetJson
import cc.joycreator.joybrush.core.puppet.PuppetLook
import cc.joycreator.joybrush.core.puppet.PuppetPins
import cc.joycreator.joybrush.core.puppet.PuppetStage
import java.io.File
import java.util.UUID

/**
 * W1-P026: a drawing with puppet pins goes to the Avatar room as a character (hand-off contract
 * `P026-contract-joybrush-to-avatar.md`). JoyBrush cannot see the app's classes, so, as Send to Studio does, the picture
 * is staged in a cache folder and the room's door is started by class name:
 *
 *     <cacheDir>/jb-avatar-<uuid>/art.png      the drawing's [frame], flattened as the Export menu's PNG makes it
 *     <cacheDir>/jb-avatar-<uuid>/puppet.json  joybrush.puppet/1: name, art.png's size, the pins (0..1 of art.png)
 *     <cacheDir>/jb-avatar-<uuid>/mouth-Aa.png, button-1.png, ...   the character board: each other board given a part,
 *                                              art.png's size from that board's top-left, the body under it, listed in puppet.json's "drawings"
 *
 * The receiver owns the folder from then on and deletes it. A failure here deletes it and says why in words.
 */
object AvatarExport {
    const val RECEIVER = "cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity"
    const val EXTRA_STAGE = "joybrush_avatar_stage"
    /** W1-P026 way back: the drawing's file in JoyBrush's list ("Drawing 3.joybrush"), so the character can reopen it. */
    const val EXTRA_DRAWING = "joybrush_avatar_drawing"
    private const val TAG = "JoyBrushAvatar"

    /**
     * The part of the drawing the pins are measured on and art.png shows, in document px: the drawing's page (its
     * Canvas board when it has one, as Send to Studio uses), else the canvas page. Null while the drawing is opening.
     */
    fun frame(canvas: JbCanvasView): RectPx? {
        frameBoard(canvas)?.rect?.let { return it }
        val w = canvas.pageWidth
        val h = canvas.pageHeight
        return if (w > 0 && h > 0) RectPx(0, 0, w, h) else null
    }

    /** The board art.png is made from, or null when the drawing has none (art.png is then the canvas page). */
    private fun frameBoard(canvas: JbCanvasView): Board? =
        canvas.boardDocument?.boards?.firstOrNull { it.kind == BoardKind.CANVAS }?.takeIf { it.rect.w > 0 && it.rect.h > 0 }

    /**
     * The character board: the drawing's boards other than the one art.png is made from, each of which can be a mouth shape
     * or a face button. None when the drawing has no board of its own.
     */
    fun otherBoards(canvas: JbCanvasView): List<Board> {
        val main = frameBoard(canvas) ?: return emptyList()
        return canvas.boardDocument?.boards.orEmpty().filter { it.id != main.id && it.rect.w > 0 && it.rect.h > 0 }
    }

    /**
     * Stage the drawing and open it in the Avatar room. [done] runs on the UI thread with null once the room was asked
     * to open, else the reason in plain words (nothing is left behind).
     */
    fun open(activity: Activity, canvas: JbCanvasView, name: String, pins: PuppetPins, boards: PuppetBoards = PuppetBoards(),
        drawingFile: String? = null, done: (String?) -> Unit) {
        val ui = Handler(Looper.getMainLooper())
        val region = frame(canvas) ?: return done(activity.getString(R.string.jb_puppet_not_ready))
        if (pins.isEmpty) return done(activity.getString(R.string.jb_puppet_no_pins))
        val stage = File(activity.cacheDir, "jb-avatar-" + UUID.randomUUID())
        if (!stage.mkdirs()) return done(activity.getString(R.string.jb_puppet_failed, "The phone's storage is full."))
        val fail: (String) -> Unit = { why ->
            stage.deleteRecursively()
            ui.post { done(activity.getString(R.string.jb_puppet_failed, why)) }
        }
        // Same-named boards are told apart as the character board showed them, so a button has the name that was picked.
        val boardNames = BoardNames.distinct(otherBoards(canvas).map { it.id to it.name })
        canvas.snapshotPicture({ snap ->
            Thread({
                try {
                    // The lines as they look, the paper left out: a character is cut out of its paper (as the Export
                    // menu's "without paper" picture is).
                    val shown = ExportPicture.asShown(snap)
                    val png = CanvasPng.encodeRegion(shown, region, false)
                    val size = pngSize(png) ?: throw IllegalStateException("The picture could not be made.")
                    val byId = shown.doc.boards.associateBy { it.id }
                    val drawings = PuppetStage.plan(boards, byId.mapValues { boardNames[it.key] ?: it.value.name })
                    if (drawings.isEmpty()) File(stage, "art.png").writeBytes(png) else {
                        // The boards given a part are not the body, even where they lie on its page.
                        val pictures = PuppetPictures(png, PuppetLook.holes(region, drawings.map { byId.getValue(it.boardId).rect }))
                        try {
                            File(stage, "art.png").writeBytes(pictures.art)
                            // Each: the same picture path, art.png's size from the board's own top-left, so a face drawn in
                            // the same spot on its board lands on the same spot of the character, over the body.
                            for (d in drawings) {
                                val b = byId.getValue(d.boardId).rect
                                val extra = CanvasPng.encodeRegion(shown, RectPx(b.x, b.y, region.w, region.h), false)
                                if (pngSize(extra) != size) throw IllegalStateException("The board \"${byId.getValue(d.boardId).name}\" could not be made.")
                                File(stage, d.file).writeBytes(pictures.look(extra, b))
                            }
                        } finally { pictures.close() }
                    }
                    File(stage, "puppet.json").writeText(PuppetJson.encodeStage(name, size.first, size.second, pins, drawings), Charsets.UTF_8)
                    ui.post {
                        if (activity.isFinishing || activity.isDestroyed) { stage.deleteRecursively(); return@post }
                        try {
                            activity.startActivity(Intent().setClassName(activity.packageName, RECEIVER)
                                .putExtra(EXTRA_STAGE, stage.absolutePath)
                                .also { i -> drawingFile?.let { i.putExtra(EXTRA_DRAWING, it) } })
                            done(null)
                        } catch (e: Exception) {
                            // Only a build without the Avatar room lands here.
                            Log.w(TAG, "Avatar room did not open", e)
                            stage.deleteRecursively()
                            done(activity.getString(R.string.jb_puppet_failed, "Avatar Studio isn't in this build."))
                        }
                    }
                } catch (_: OutOfMemoryError) {
                    fail(activity.getString(R.string.jb_puppet_low_memory))
                } catch (e: Exception) {
                    Log.w(TAG, "puppet stage failed", e)
                    fail(e.message ?: "The picture could not be made.")
                }
            }, "jb-avatar-stage").start()
        }, { why -> fail("Could not read the drawing: $why") })
    }

    /** Width and height from a PNG's header (the receiver checks puppet.json's size against it), or null. */
    internal fun pngSize(b: ByteArray): Pair<Int, Int>? {
        val sig = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
        if (b.size < 24 || (0 until 8).any { b[it] != sig[it] }) return null
        fun int32(at: Int) = ((b[at].toInt() and 0xff) shl 24) or ((b[at + 1].toInt() and 0xff) shl 16) or
            ((b[at + 2].toInt() and 0xff) shl 8) or (b[at + 3].toInt() and 0xff)
        val w = int32(16)
        val h = int32(20)
        return if (w > 0 && h > 0) Pair(w, h) else null
    }
}
