package cc.joycreator.joybrush.android.picture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import cc.joycreator.joybrush.android.library.DrawingLibrary
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.io.PictureDrawing
import cc.joycreator.joybrush.core.doc.DocOps
import java.nio.ByteBuffer
import java.util.UUID

/**
 * EVD-a / EVD-d: a new Library drawing whose page has a chosen size, either empty or with a photo as its bottom layer
 * (the page then takes the photo's size). The file is written before JoyBrush opens it, so the page is that size from
 * the first frame: a plain new drawing's page is the screen it opens on. File thread.
 */
object SizedDrawing {
    const val PHOTO_LAYER = "Photo"

    /** An empty drawing [w] x [h] ([name] null: the Library's next "Drawing 4"). The intent that opens it, or null with nothing left behind. */
    fun empty(context: Context, w: Int, h: Int, name: String?): Intent? =
        save(context, JbContents(DocOps.newDocument("jb-" + UUID.randomUUID(), name ?: "Drawing", w, h) { UUID.randomUUID().toString() },
            emptyMap(), emptyMap(), null), name)

    /** [bitmap] (ARGB_8888) as the bottom layer, the page its size; an empty layer on top to paint on. */
    fun fromPicture(context: Context, bitmap: Bitmap, name: String, layerName: String = PHOTO_LAYER): Intent? {
        val made = try { contentsOf(bitmap, name, layerName) } catch (_: Exception) { return null }
        return save(context, made, name)
    }

    /**
     * ARGB_8888 is held premultiplied, R G B A byte order: the archive's own tile format. Read a tile row at a time
     * (EVD-p): a 256-row strip of the bitmap, copied out as it is stored, so the photo is never held twice whole.
     */
    fun contentsOf(bitmap: Bitmap, name: String, layerName: String): JbContents =
        PictureDrawing.contents("jb-" + UUID.randomUUID(), name, bitmap.width, bitmap.height,
            { UUID.randomUUID().toString() }, layerName) { y0, rows, into ->
            val part = Bitmap.createBitmap(bitmap, 0, y0, bitmap.width, rows)
            try { part.copyPixelsToBuffer(ByteBuffer.wrap(into, 0, rows * bitmap.width * 4)) }
            finally { if (part !== bitmap) part.recycle() }
        }

    /** [made] as a new Library drawing called [name] (null: the Library's own); null (and no drawing left on the list) when it can't be written. */
    fun save(context: Context, made: JbContents, name: String?): Intent? {
        val fresh = DrawingLibrary.create(context) ?: return null
        val open = DrawingLibrary.openIntent(context, fresh)
        try {
            val target = DrawingLibrary.fileToOpen(context, open) ?: throw IllegalStateException("no drawing folder")
            JbArchive.save(target, made)
        } catch (_: Exception) {
            try { DrawingLibrary.delete(context, fresh) } catch (_: Exception) { }
            return null
        }
        if (name != null) DrawingLibrary.rename(context, fresh, name)
        return open
    }
}
