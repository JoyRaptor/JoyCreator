package cc.joycreator.joybrush.android.board

import android.graphics.Bitmap
import android.graphics.Canvas
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.DocBoardScroll
import com.fadcam.doc.AndroidTextMeasurer
import com.fadcam.doc.DocDrawer
import com.fadcam.doc.DocPage
import com.fadcam.doc.DocPictures
import com.fadcam.markdoc.DocLooks
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * DOC-1h: the pages of a drawing's document boards, laid out and drawn by the shared document engine (studiokit DocPage and
 * DocDrawer: the same words, wrapping and looks as the Capture prompter and Studio's document object).
 *
 * A board's page is laid out at the board's own width in document px, so one page px is one drawing px: a scroll saved in page
 * px is the same on every zoom and every phone. [picture] draws the window the board shows into a bitmap the size of the board
 * (smaller for a very large board, [MAX_SIDE]); the canvas draws that under the layers inside the board.
 *
 * One thread only (the main thread): the measurer's Paints and the strip cache are not shared.
 */
class DocBoardPages {
    private class Entry(val key: String, val page: DocPage, val drawer: DocDrawer)

    private val measurer = AndroidTextMeasurer()
    private val entries = HashMap<String, Entry>()
    private val pictures = HashMap<String, DocPictures>()

    /** The pictures board [id]'s document names, once read; true when its page has to be drawn again. */
    fun setPictures(id: String, p: DocPictures): Boolean {
        if ((pictures[id] ?: DocPictures.NONE) === p) return false
        pictures[id] = p
        return true
    }

    /** The laid-out page of document board [b] (made again when its words, look or width change). */
    fun page(b: Board): DocPage? = entry(b)?.page

    /** How far [b]'s page can scroll (page px): 0 when it fits in the board. */
    fun maxScroll(b: Board): Float {
        val p = page(b) ?: return 0f
        return DocBoardScroll.max(p.layout.height, b.rect.h.toFloat())
    }

    /**
     * The window [b] shows at [scroll] page px, as a bitmap of the board's shape ([MAX_SIDE] at most along its longer side).
     * [reuse] is filled again when it has the right size; the caller owns the result.
     */
    fun picture(b: Board, scroll: Float, reuse: Bitmap? = null): Bitmap? {
        val e = entry(b) ?: return null
        val s = scaleFor(b)
        val w = max(1, (b.rect.w * s).roundToInt())
        val h = max(1, (b.rect.h * s).roundToInt())
        val bmp = if (reuse != null && !reuse.isRecycled && reuse.width == w && reuse.height == h) reuse
            else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(e.page.look.background)                       // the look's paper under a page shorter than the board
        c.save()
        c.scale(s, s)
        e.drawer.draw(c, DocBoardScroll.clamp(scroll, maxScroll(b)), b.rect.h.toFloat())
        c.restore()
        return bmp
    }

    /** Forget the pages of boards that are gone (and every page with [all]). */
    fun retain(ids: Set<String>, all: Boolean = false) {
        if (all) pictures.clear() else pictures.keys.retainAll(ids)
        val it = entries.entries.iterator()
        while (it.hasNext()) { val e = it.next(); if (all || e.key !in ids) { e.value.drawer.release(); it.remove() } }
    }

    private fun entry(b: Board): Entry? {
        val d = b.doc ?: return null
        if (b.kind != BoardKind.DOCUMENT) return null
        val pics = pictures[b.id] ?: DocPictures.last(d.path)
        val key = "${b.rect.w}|${d.look}|${d.text.length}|${d.text.hashCode()}|${System.identityHashCode(pics)}"
        entries[b.id]?.let { if (it.key == key) return it; it.drawer.release() }
        val page = DocPage.of(d.text, b.rect.w.toFloat(), DocLooks.byId(d.look), measurer, pics)
        val drawer = DocDrawer(DocDrawer.DEFAULT_STRIP_PX).apply { setDocument(page) }
        return Entry(key, page, drawer).also { entries[b.id] = it }
    }

    companion object {
        /** The longest side of a board's page picture (px): a 4K board still costs one 2048 px texture. */
        const val MAX_SIDE = 2048
        fun scaleFor(b: Board): Float = minOf(1f, MAX_SIDE.toFloat() / max(b.rect.w, b.rect.h).coerceAtLeast(1))
    }
}
