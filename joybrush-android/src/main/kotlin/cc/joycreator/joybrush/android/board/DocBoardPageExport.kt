package cc.joycreator.joybrush.android.board

import android.graphics.Bitmap
import android.graphics.Canvas
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.DocBoardScroll
import cc.joycreator.joybrush.core.doc.RectPx
import com.fadcam.doc.AndroidTextMeasurer
import com.fadcam.doc.DocDrawer
import com.fadcam.doc.DocPage
import com.fadcam.markdoc.DocLooks

/**
 * DOC-1h: a document board's page for its export: the window the board shows (its saved scroll) at full size, one document
 * px to one pixel, handed out a block at a time as straight opaque RGBA8 (the export lays it as the floor under the layers,
 * where the paper would go). Any thread: it owns its own measurer and bitmap.
 */
object DocBoardPageExport {
    /** The largest page this will draw for an export (the export's own region limit is checked again after). */
    private const val MAX_PX = 64L * 1024 * 1024

    fun underlay(b: Board): ((RectPx) -> ByteArray)? {
        val d = b.doc ?: return null
        val r = b.rect
        if (r.w <= 0 || r.h <= 0 || r.w.toLong() * r.h > MAX_PX) return null
        val page = DocPage.of(d.text, r.w.toFloat(), DocLooks.byId(d.look), AndroidTextMeasurer(), com.fadcam.doc.DocPictures.last(d.path))
        val scroll = DocBoardScroll.clamp(d.scroll, DocBoardScroll.max(page.layout.height, r.h.toFloat()))
        val bmp = Bitmap.createBitmap(r.w, r.h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(page.look.background)
        c.translate(0f, -scroll)
        DocDrawer.paintRange(c, page, scroll, scroll + r.h)
        return { block -> rgba(bmp, r, block) }
    }

    /** [block] (document px) of the page as RGBA8, opaque; outside the board it is the look's paper colour. */
    private fun rgba(bmp: Bitmap, board: RectPx, block: RectPx): ByteArray {
        val out = ByteArray(block.w * block.h * 4)
        val row = IntArray(block.w)
        for (y in 0 until block.h) {
            val py = block.y + y - board.y
            val inside = py in 0 until bmp.height
            if (inside) {
                val x0 = maxOf(0, block.x - board.x); val x1 = minOf(bmp.width, block.x + block.w - board.x)
                java.util.Arrays.fill(row, bmp.getPixel(0, py))
                if (x1 > x0) bmp.getPixels(row, x0 - (block.x - board.x), block.w, x0, py, x1 - x0, 1)
            } else java.util.Arrays.fill(row, bmp.getPixel(0, py.coerceIn(0, bmp.height - 1)))
            var o = y * block.w * 4
            for (p in row) {
                out[o++] = (p ushr 16).toByte(); out[o++] = (p ushr 8).toByte(); out[o++] = p.toByte(); out[o++] = 0xFF.toByte()
            }
        }
        return out
    }
}
