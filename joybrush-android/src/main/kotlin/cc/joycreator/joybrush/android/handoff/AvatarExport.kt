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
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.puppet.PuppetJson
import cc.joycreator.joybrush.core.puppet.PuppetPins
import java.io.File
import java.util.UUID

/**
 * W1-P026: a drawing with puppet pins goes to the Avatar room as a character (hand-off contract
 * `P026-contract-joybrush-to-avatar.md`). JoyBrush cannot see the app's classes, so, as Send to Studio does, the picture
 * is staged in a cache folder and the room's door is started by class name:
 *
 *     <cacheDir>/jb-avatar-<uuid>/art.png      the drawing's [frame], flattened as the Export menu's PNG makes it
 *     <cacheDir>/jb-avatar-<uuid>/puppet.json  joybrush.puppet/1: name, art.png's size, the pins (0..1 of art.png)
 *
 * The receiver owns the folder from then on and deletes it. A failure here deletes it and says why in words.
 */
object AvatarExport {
    const val RECEIVER = "cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity"
    const val EXTRA_STAGE = "joybrush_avatar_stage"
    private const val TAG = "JoyBrushAvatar"

    /**
     * The part of the drawing the pins are measured on and art.png shows, in document px: the drawing's page (its
     * Canvas board when it has one, as Send to Studio uses), else the canvas page. Null while the drawing is opening.
     */
    fun frame(canvas: JbCanvasView): RectPx? {
        canvas.boardDocument?.boards?.firstOrNull { it.kind == BoardKind.CANVAS }?.rect
            ?.takeIf { it.w > 0 && it.h > 0 }?.let { return it }
        val w = canvas.pageWidth
        val h = canvas.pageHeight
        return if (w > 0 && h > 0) RectPx(0, 0, w, h) else null
    }

    /**
     * Stage the drawing and open it in the Avatar room. [done] runs on the UI thread with null once the room was asked
     * to open, else the reason in plain words (nothing is left behind).
     */
    fun open(activity: Activity, canvas: JbCanvasView, name: String, pins: PuppetPins, done: (String?) -> Unit) {
        val ui = Handler(Looper.getMainLooper())
        val region = frame(canvas) ?: return done(activity.getString(R.string.jb_puppet_not_ready))
        if (pins.isEmpty) return done(activity.getString(R.string.jb_puppet_no_pins))
        val stage = File(activity.cacheDir, "jb-avatar-" + UUID.randomUUID())
        if (!stage.mkdirs()) return done(activity.getString(R.string.jb_puppet_failed, "The phone's storage is full."))
        val fail: (String) -> Unit = { why ->
            stage.deleteRecursively()
            ui.post { done(activity.getString(R.string.jb_puppet_failed, why)) }
        }
        canvas.snapshotPicture({ snap ->
            Thread({
                try {
                    // The lines as they look, the paper left out: a character is cut out of its paper (as the Export
                    // menu's "without paper" picture is).
                    val png = CanvasPng.encodeRegion(ExportPicture.asShown(snap), region, false)
                    val size = pngSize(png) ?: throw IllegalStateException("The picture could not be made.")
                    File(stage, "art.png").writeBytes(png)
                    File(stage, "puppet.json").writeText(PuppetJson.encodeStage(name, size.first, size.second, pins), Charsets.UTF_8)
                    ui.post {
                        if (activity.isFinishing || activity.isDestroyed) { stage.deleteRecursively(); return@post }
                        try {
                            activity.startActivity(Intent().setClassName(activity.packageName, RECEIVER)
                                .putExtra(EXTRA_STAGE, stage.absolutePath))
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
