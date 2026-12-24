package cc.joycreator.joybrush.android.board

import android.graphics.Bitmap
import cc.joycreator.joybrush.androidkit.CanvasGestures
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.DocBoardScroll
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.view.ViewTransform

/**
 * DOC-1h: the document boards of the open drawing, on the canvas. Keeps each board's page picture on the paper (under
 * every layer, so paint goes over it) and scrolls it under a finger: web-page chaining (owner D1): a drag on a LOCKED,
 * open document board scrolls its words up and down until the end, then the page takes the rest; sideways always pans.
 * An unlocked board does not scroll (it moves and resizes instead, as every board). A collapsed board shows no page.
 *
 * Fingers reach this only once a pen has been seen (G1: before that a finger draws); CanvasGestures decides that.
 * The scroll is saved with the drawing at the end of the drag, as a view change: never an undo step.
 * UI thread only.
 */
class DocBoardRuntime(private val host: Host) {
    interface Host {
        val context: android.content.Context
        val view: ViewTransform
        fun setUnderlay(id: String, rect: RectPx?, picture: Bitmap?, uploaded: () -> Unit)
        fun retainUnderlays(keep: Set<String>)
        fun saveView(change: (JbDocument) -> JbDocument)
    }

    private class Shown(var board: Board, var scroll: Float, var bitmap: Bitmap? = null, var busy: Boolean = false, var dirty: Boolean = false)

    private val pages = DocBoardPages()
    private val shown = LinkedHashMap<String, Shown>()
    private var dragging: Shown? = null

    /** The drawing's boards changed (or a drawing opened): pages are made, moved or taken away to match. */
    fun documentChanged(doc: JbDocument?) {
        val boards = doc?.boards.orEmpty().filter { it.kind == BoardKind.DOCUMENT && it.doc != null && it.doc?.collapsed != true }
        val keep = boards.map { it.id }.toSet()
        shown.keys.filter { it !in keep }.forEach { id -> shown.remove(id); host.setUnderlay(id, null, null) {} }
        pages.retain(keep)
        host.retainUnderlays(keep)
        for (b in boards) {
            val s = shown[b.id]
            if (s == null) { shown[b.id] = Shown(b, b.doc!!.scroll).also { push(it) }; freshen(b.doc!!.path); continue }
            val changed = s.board != b
            val otherWords = s.board.doc?.path != b.doc?.path || s.board.doc?.text != b.doc?.text
            if (s !== dragging) s.scroll = b.doc!!.scroll
            s.board = b
            if (changed) push(s)
            if (otherWords) freshen(b.doc!!.path)   // another file, or an Undo that brought back words the file no longer has
        }
    }

    // ── the file is the truth (owner, 12-23): changed in another app, the board shows the new words at the same line ──

    private val watch by lazy {
        com.fadcam.doc.DocWatch(host.context, object : com.fadcam.doc.DocWatch.Room {
            override fun documents(): Collection<String> = shown.values.mapNotNull { it.board.doc?.path?.ifBlank { null } }.distinct()
            override fun changed(rel: String) = freshen(rel)
        })
    }

    /** The paint room is in front, or left it. */
    fun front(on: Boolean) { if (on) watch.start() else watch.stop() }

    /** Read [path] again; boards whose words differ get the new ones. A file that is gone leaves the board its words. */
    private fun freshen(path: String) {
        if (path.isBlank()) return
        val had = shown.values.firstOrNull { it.board.doc?.path == path }?.board?.doc?.text ?: return
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute {
            val text = DocBoardFiles.read(host.context, path)
            val pics = com.fadcam.doc.DocPictures.read(host.context, path, com.fadcam.markdoc.MdParser.parse(text ?: had))
            main.post {
                for (s in shown.values.toList()) {
                    val d = s.board.doc ?: continue
                    if (d.path != path) continue
                    val again = pages.setPictures(s.board.id, pics)
                    if (text == null || text == d.text) { if (again) push(s); continue }
                    val was = pages.page(s.board)?.layout
                    val now = s.board.copy(doc = d.copy(text = text))
                    val to = pages.page(now)?.layout
                    val scroll = if (was != null && to != null) com.fadcam.markdoc.DocScroll.carry(was, to, s.scroll) else s.scroll
                    val max = pages.maxScroll(now)
                    s.scroll = minOf(scroll, max)
                    host.saveView { doc -> BoardDocumentOps.setDocScroll(BoardDocumentOps.setDocFile(doc, now.id, path, text), now.id, scroll, max) }
                }
            }
        }
    }

    /** The finger handler for CanvasGestures; set it on the canvas once. */
    val fingerScroll = object : CanvasGestures.FingerScroll {
        override fun move(startX: Float, startY: Float, dx: Float, dy: Float): FloatArray {
            val s = dragging ?: under(startX, startY)?.also { dragging = it } ?: return floatArrayOf(dx, dy)
            val v = host.view
            // The finger's move in document px, so a turned or zoomed page scrolls along its own lines.
            val (ax, ay) = v.screenToDoc(startX, startY)
            val (bx, by) = v.screenToDoc(startX + dx, startY + dy)
            val max = pages.maxScroll(s.board)
            val r = DocBoardScroll.chain(s.scroll, max, bx - ax, by - ay, 1f)
            if (r.scroll != s.scroll) { s.scroll = r.scroll; push(s) }
            // What the page still takes, back in screen px.
            val (cx, cy) = v.docToScreen(ax, ay)
            val (ex, ey) = v.docToScreen(ax + r.pageDx, ay + r.pageDy)
            return floatArrayOf(ex - cx, ey - cy)
        }

        override fun end() {
            val s = dragging ?: return
            dragging = null
            val id = s.board.id
            val scroll = s.scroll
            val max = pages.maxScroll(s.board)
            // The emulator draws no page, so a check reads this line (DOC-1i, with the hidden-tap lines of the same tag).
            if (scroll != s.board.doc?.scroll) android.util.Log.i("JoyBrushHiddenTap", "document scrolled: ${s.board.name} to ${scroll.toInt()} of ${max.toInt()}")
            if (scroll != s.board.doc?.scroll) host.saveView { d -> BoardDocumentOps.setDocScroll(d, id, scroll, max) }
        }

        override fun putBack() {
            val s = dragging ?: return
            s.scroll = s.board.doc?.scroll ?: return
            push(s)
        }
    }

    /** DOC-1w: a link's words under a finger on a locked document board: the board and the link as written. */
    fun linkAt(x: Float, y: Float): Pair<Board, String>? {
        if (shown.isEmpty()) return null
        val (dx, dy) = host.view.screenToDoc(x, y)
        val s = shown.values.lastOrNull { s ->
            val r = s.board.rect
            s.board.locked && dx >= r.x && dy >= r.y && dx < r.x.toLong() + r.w && dy < r.y.toLong() + r.h
        } ?: return null
        val page = pages.page(s.board) ?: return null
        val slop = 8f * host.context.resources.displayMetrics.density / host.view.zoom.coerceAtLeast(.01f)
        val link = com.fadcam.markdoc.DocHit.linkAt(page.layout, page.measurer, dx - s.board.rect.x, dy - s.board.rect.y + s.scroll, slop)
        return link?.let { s.board to it }
    }

    /** The links of board [id]'s page, words and target, each once (its menu lists them: before a pen has been seen a finger paints). */
    fun links(id: String): List<Pair<String, String>> {
        val page = shown[id]?.let { pages.page(it.board) } ?: return emptyList()
        return com.fadcam.markdoc.DocHit.links(page.layout, page.measurer).map { it.words to it.target }.distinct()
    }

    /** Follows a link: a heading of the same page is scrolled to, anything else opens over the drawing. */
    fun follow(board: Board, link: String) {
        val s = shown[board.id]
        val to = com.fadcam.joyfolder.DocLink.of(link)
        val page = s?.let { pages.page(it.board) }
        if (to.kind == com.fadcam.joyfolder.DocLink.Kind.HEADING && s != null && page != null) {
            val i = page.layout.headings.indexOfFirst { com.fadcam.joyfolder.DocLink.sameHeading(it.text, to.heading) }
            if (i >= 0) {
                val max = pages.maxScroll(s.board)
                val at = com.fadcam.markdoc.DocScroll.toHeading(page.layout, s.board.rect.h.toFloat(), i).coerceIn(0f, max)
                s.scroll = at
                push(s)
                host.saveView { d -> BoardDocumentOps.setDocScroll(d, board.id, at, max) }
                android.util.Log.i("JoyBrushHiddenTap", "document link: at heading ${page.layout.headings[i].text}")
                return
            }
        }
        android.util.Log.i("JoyBrushHiddenTap", "document link: opens $link")
        host.context.startActivity(android.content.Intent().setClassName(host.context.packageName, "com.fadcam.ui.library.DocLinkActivity")
            .putExtra("doc_path", board.doc?.path.orEmpty()).putExtra("doc_link", link))
    }

    /** Whether a finger here scrolls a document (view px), whatever job a finger has elsewhere. */
    fun scrollsAt(x: Float, y: Float): Boolean = under(x, y) != null

    /** The document board a finger landed on that scrolls: open, locked, and taller than it shows. */
    private fun under(x: Float, y: Float): Shown? {
        val (dx, dy) = host.view.screenToDoc(x, y)
        return shown.values.lastOrNull { s ->
            val r = s.board.rect
            s.board.locked && dx >= r.x && dy >= r.y && dx < r.x.toLong() + r.w && dy < r.y.toLong() + r.h &&
                pages.maxScroll(s.board) > 0f
        }
    }

    /** Draws the board's window again and hands it to the canvas; one upload in flight per board, the newest wins. */
    private fun push(s: Shown) {
        if (s.busy) { s.dirty = true; return }
        val bmp = pages.picture(s.board, s.scroll, s.bitmap) ?: return
        s.bitmap = bmp
        s.busy = true
        host.setUnderlay(s.board.id, s.board.rect, bmp) {
            s.busy = false
            if (s.dirty && shown[s.board.id] === s) { s.dirty = false; push(s) }
        }
    }

    /**
     * The graphics were lost: the canvas forgot every page texture, and an upload queued before the loss never reports
     * back. Every page is sent again (call it once the canvas has its drawing back).
     */
    fun graphicsRestored() {
        for (s in shown.values) { s.busy = false; s.dirty = false; push(s) }
    }

    fun release() {
        watch.stop()
        shown.keys.toList().forEach { host.setUnderlay(it, null, null) {} }
        shown.clear(); pages.retain(emptySet(), all = true); dragging = null
    }
}
