package cc.joycreator.joybrush.android.library

import android.content.Context
import android.graphics.Canvas
import java.io.File
import java.io.InputStream

/**
 * FLD-f step 1: what a person drew over other apps with the floating recorder, opened in JoyBrush as a copy. Those
 * drawings are the app's own (`project.fadrec`), which this module cannot see, so the app installs a [Host] that finds
 * and reads them, and draws each thing with the recorder's own code: the copy is the same picture by construction.
 * [ScreenDrawingImport] turns what was read into a JoyBrush drawing. Nothing here ever writes to the original.
 */
object ScreenDrawings {

    /** One drawing on the list. */
    class Entry(@JvmField val file: File, @JvmField val name: String, @JvmField val modified: Long)

    /** Draws a layer's things, in the order they were made, onto an empty picture the size of the screen. */
    fun interface Painter { fun draw(canvas: Canvas) }

    /** [things]: how many there are to see. [opacity] as the recorder shows it, 0..1. */
    class Layer(@JvmField val name: String, @JvmField val visible: Boolean, @JvmField val locked: Boolean,
                @JvmField val opacity: Float, @JvmField val things: Int, @JvmField val painter: Painter)

    /**
     * [board]: the colour of the board behind the page (ARGB), 0 for none (the app below showed). [reachX], [reachY]: the
     * farthest right and down anything was drawn, in pixels; the file does not say how big the screen was.
     */
    class Page(@JvmField val name: String, @JvmField val board: Int, @JvmField val layers: List<Layer>,
               @JvmField val activeLayer: Int, @JvmField val reachX: Float, @JvmField val reachY: Float)

    /**
     * [damaged]: things in it that could not be read and are left out. [cutShort]: the file ends too early (the phone went
     * off while it was being written, say), and this is what came before that.
     */
    class Read(@JvmField val name: String?, @JvmField val pages: List<Page>, @JvmField val currentPage: Int,
               @JvmField val damaged: Int, @JvmField val cutShort: Boolean)

    interface Host {
        /** Every screen drawing on the phone, newest first. Reads files, cheaply. */
        fun list(context: Context): List<Entry>

        /** The whole drawing. Throws when nothing in it can be read. Never writes. */
        fun read(input: InputStream): Read
    }

    @Volatile private var host: Host? = null

    @JvmStatic fun install(h: Host?) { host = h }

    @JvmStatic fun installed(): Boolean = host != null

    fun list(context: Context): List<Entry> = try { host?.list(context) ?: emptyList() } catch (e: RuntimeException) {
        android.util.Log.w("JoyBrushScreen", "screen drawings not listed", e); emptyList()
    }

    fun read(input: InputStream): Read = (host ?: throw IllegalStateException("no screen drawings here")).read(input)

    /** "Screen_drawing_2026-12-24_15-12-03" as a person would write it. */
    fun plainName(name: String): String = name.replace('_', ' ').trim().ifEmpty { "Screen drawing" }
}
