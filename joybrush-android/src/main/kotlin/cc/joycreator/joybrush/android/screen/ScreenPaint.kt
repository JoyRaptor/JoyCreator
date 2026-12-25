package cc.joycreator.joybrush.android.screen

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.UnibrushResources
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.input.FingerSettings

/**
 * JoyBrush's canvas without its room, for drawing over another app (FLD-f step 3). It holds graphics memory only while it is
 * open: [close] hands back a plain picture of what is painted, lets the graphics go, and keeps the drawing in memory for the
 * next [open]. Nothing in the app opens it yet; the step 3 test does. Main thread.
 */
class ScreenPaint(private val context: Context) {
    fun interface Said { fun say(words: String) }
    fun interface Picture { fun taken(picture: Bitmap?) }

    private var canvas: JbCanvasView? = null
    private var kept: JbContents? = null
    private var argb = 0xFFFF0000.toInt()
    private var width = 8f
    private var erasing = false

    /** True once a stroke can be laid. */
    var ready = false
        private set
    var canUndo = false
        private set
    var canRedo = false
        private set

    /** Something went wrong, in words. */
    var onProblem: Said? = null

    /** The view to put in the window. [whenReady] comes once what was painted before is back and a stroke can be laid. */
    fun open(whenReady: Runnable): View {
        val c = JbCanvasView(context)
        canvas = c
        c.seeThrough = true
        c.setMediaAtlas(true)
        c.brushPngs = UnibrushResources()::pngs
        c.fingerSettings = FingerSettings(everyFingerPaints = true)
        c.onHistoryChanged = { u, r -> canUndo = u; canRedo = r }
        c.onRefused = { why -> onProblem?.say(why) }
        applyBrush()
        c.onReady = { if (canvas === c) bringBack(c, whenReady) }
        return c
    }

    private fun bringBack(c: JbCanvasView, whenReady: Runnable) {
        fun done() { if (canvas === c) { ready = true; whenReady.run() } }
        val was = kept ?: return done()
        try {
            c.load(was, { why -> onProblem?.say(why); done() }) { done() }
        } catch (e: Exception) {
            onProblem?.say(e.message ?: "The paint could not be put back"); done()
        }
    }

    fun pen(argb: Int, widthPx: Float) { this.argb = argb; width = widthPx; erasing = false; applyBrush() }
    fun eraser(widthPx: Float) { width = widthPx; erasing = true; applyBrush() }

    private fun applyBrush() {
        val c = canvas ?: return
        val id = if (erasing) "joybrush.eraser" else "joybrush.ink"
        val b = BrushLibrary.builtIn().first { it.id == id }
        c.preset = b.copy(size = b.size.copy(base = width))
        c.colorArgb = argb
    }

    fun undo() { canvas?.undo() }
    fun redo() { canvas?.redo() }

    /**
     * Ends the painting: [done] gets what is on the screen (null when it could not be read), and only then may the view leave
     * its window, which lets the graphics memory go.
     */
    fun close(done: Picture) {
        val c = canvas ?: return done.taken(null)
        ready = false
        fun end(b: Bitmap?) { if (canvas === c) canvas = null; done.taken(b) }
        fun look() {
            if (c.width <= 0 || c.height <= 0 || !c.holder.surface.isValid) return end(null)
            val shot = Bitmap.createBitmap(c.width, c.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(c, shot, { code -> end(if (code == PixelCopy.SUCCESS) shot else null) }, Handler(Looper.getMainLooper()))
        }
        c.snapshot({ all -> kept = all; look() }, { why -> onProblem?.say(why); look() })
    }
}
