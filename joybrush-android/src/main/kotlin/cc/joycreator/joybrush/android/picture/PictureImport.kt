package cc.joycreator.joybrush.android.picture

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import cc.joycreator.joybrush.android.JoybotPaste
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.core.doc.RectPx

/**
 * EVD-a / EVD-e: pictures from the phone into the open drawing, each on a layer of its own. This half runs off the main
 * thread: each picture is read only as large as its place needs ([PicturePlacement]) and made into the same paint
 * tiles Select's Paste puts down ([JoybotPaste]), so on the canvas it is ordinary paint: selected, moved, scaled,
 * turned and cornered like any paint. The screen then lays them down as ONE undo step.
 */
object PictureImport {
    /** At most this many at once: each is a layer. */
    const val MOST = 12

    /** One picture, ready to lay down; [clip] null with [problem] when it could not be read. */
    class Prepared(val name: String, val clip: PaintClip?, val w: Int, val h: Int, val problem: String? = null)

    /** Off the main thread. [area] is where they go on the page (document px). */
    fun prepare(resolver: ContentResolver, uris: List<Uri>, area: RectPx): List<Prepared> {
        val some = uris.take(MOST)
        val cells = PicturePlacement.cells(some.size, area)
        // Only the last one laid down stays in the hand, and only there does the larger picture help.
        return some.mapIndexed { i, uri -> one(resolver, uri, cells[i], i, sharp = some.size == 1) }
    }

    private fun one(resolver: ContentResolver, uri: Uri, cell: RectPx, i: Int, sharp: Boolean): Prepared {
        val name = PictureDecode.name(resolver, uri) ?: "Picture ${i + 1}"
        return try {
            val side = if (sharp) PicturePlacement.sharpSide(cell, JoybotPaste.maxSide, free(), cc.joycreator.joybrush.androidkit.select.PaintLift.PLAN_BYTES_PER_TILE)
                else PicturePlacement.decodeSide(cell, JoybotPaste.maxSide)
            val bmp = PictureDecode.decode(resolver, uri, side)
                ?: return Prepared(name, null, 0, 0, "it isn't a picture this phone can read")
            fromBitmap(bmp, name, cell, sharp).also { bmp.recycle() }
        } catch (_: OutOfMemoryError) {
            Prepared(name, null, 0, 0, "this phone ran out of memory reading it")
        }
    }

    private fun free(): Long = Runtime.getRuntime().let { it.maxMemory() - it.totalMemory() + it.freeMemory() }

    /** DAY-6: all of [bmp] as paint, lying on the page at [at]. */
    private fun keptLarge(bmp: Bitmap, at: JoybotPaste.Placement): PaintClip? {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val whole = JoybotPaste.clip(px, bmp.width, bmp.height, JoybotPaste.Placement(0, 0, bmp.width, bmp.height)) ?: return null
        val sx = at.w.toDouble() / bmp.width; val sy = at.h.toDouble() / bmp.height
        return PaintClip(whole.tiles, whole.cover, laid = cc.joycreator.joybrush.core.select.Homography(
            doubleArrayOf(sx, 0.0, at.x.toDouble(), 0.0, sy, at.y.toDouble(), 0.0, 0.0, 1.0)))
    }

    /** [bmp] fitted into [cell] as paint. Main or worker thread; leaves [bmp] to the caller. */
    fun fromBitmap(bmp: Bitmap, name: String, cell: RectPx, sharp: Boolean = false): Prepared {
        val at = JoybotPaste.place(bmp.width, bmp.height, cell.w, cell.h, cell)
        if (sharp && bmp.width > at.w * 5 / 4) keptLarge(bmp, at)?.let { return Prepared(name, it, at.w, at.h) }
        val sized = if (at.w == bmp.width && at.h == bmp.height) bmp else Bitmap.createScaledBitmap(bmp, at.w, at.h, true)
        val px = IntArray(at.w * at.h)
        sized.getPixels(px, 0, at.w, 0, 0, at.w, at.h)
        if (sized !== bmp) sized.recycle()
        val clip = JoybotPaste.clip(px, at.w, at.h, at)
            ?: return Prepared(name, null, at.w, at.h, "it is completely see-through")
        return Prepared(name, clip, at.w, at.h)
    }
}
