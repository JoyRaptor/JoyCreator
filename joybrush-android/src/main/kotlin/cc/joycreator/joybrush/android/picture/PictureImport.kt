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
        return some.mapIndexed { i, uri -> one(resolver, uri, cells[i], i) }
    }

    private fun one(resolver: ContentResolver, uri: Uri, cell: RectPx, i: Int): Prepared {
        val name = PictureDecode.name(resolver, uri) ?: "Picture ${i + 1}"
        return try {
            val bmp = PictureDecode.decode(resolver, uri, PicturePlacement.decodeSide(cell, JoybotPaste.maxSide))
                ?: return Prepared(name, null, 0, 0, "it isn't a picture this phone can read")
            fromBitmap(bmp, name, cell).also { bmp.recycle() }
        } catch (_: OutOfMemoryError) {
            Prepared(name, null, 0, 0, "this phone ran out of memory reading it")
        }
    }

    /** [bmp] fitted into [cell] as paint. Main or worker thread; leaves [bmp] to the caller. */
    fun fromBitmap(bmp: Bitmap, name: String, cell: RectPx): Prepared {
        val at = JoybotPaste.place(bmp.width, bmp.height, cell.w, cell.h, cell)
        val sized = if (at.w == bmp.width && at.h == bmp.height) bmp else Bitmap.createScaledBitmap(bmp, at.w, at.h, true)
        val px = IntArray(at.w * at.h)
        sized.getPixels(px, 0, at.w, 0, 0, at.w, at.h)
        if (sized !== bmp) sized.recycle()
        val clip = JoybotPaste.clip(px, at.w, at.h, at)
            ?: return Prepared(name, null, at.w, at.h, "it is completely see-through")
        return Prepared(name, clip, at.w, at.h)
    }
}
