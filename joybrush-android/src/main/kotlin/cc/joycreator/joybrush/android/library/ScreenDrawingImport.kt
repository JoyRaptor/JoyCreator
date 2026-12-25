package cc.joycreator.joybrush.android.library

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import cc.joycreator.joybrush.android.picture.SizedDrawing
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.io.TILE_BYTES
import cc.joycreator.joybrush.androidkit.io.TileStream
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import cc.joycreator.joybrush.core.layers.LayerBudget
import cc.joycreator.joybrush.core.render.RegionRenderer
import cc.joycreator.joybrush.core.render.TileSource
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * FLD-f step 1: a screen drawing ([ScreenDrawings.Read]) as a new JoyBrush drawing. Each page is a board of its own, each
 * layer a layer with its name, strength, eye and lock; a black or white board is a locked layer at the bottom of its page,
 * and where there was none the paper is see-through, as the app below was. The paint is what the recorder draws, pixel for
 * pixel. File thread.
 */
object ScreenDrawingImport {
    /** A page never comes out larger than this a side, whatever a broken file says about where it was drawn. */
    const val MAX_SIDE = 4096
    /** A finger lifted at the very edge can be a hair past it. */
    private const val SLACK = 2f

    /** How many layers and painted tiles one drawing may hold. */
    class Room(val layers: Int, val tiles: Int)

    /** [pages] of [ofPages] are in [contents] (the rest did not fit this phone). */
    class Made(val contents: JbContents, val pages: Int, val ofPages: Int)

    /** Why there is no copy, in words for the person. */
    class Refused(message: String) : Exception(message)

    /** What opened, and what to say about it (null: nothing to say). */
    class Opened(@JvmField val intent: Intent, @JvmField val note: String?)

    /** Where the view goes once the copy is open: x, y, width, height in drawing pixels. */
    const val EXTRA_LOOK_AT = "cc.joycreator.joybrush.extra.LOOK_AT"

    const val EMPTY = "There is nothing drawn in that screen drawing yet"
    const val DAMAGED = "That screen drawing is damaged and can't be opened. It was left as it is."
    const val TOO_BIG = "That page has more on it than this phone can open in JoyBrush. The screen drawing is as it was."
    const val NOT_MADE = "That screen drawing could not be copied just now. It is still as it was."

    /**
     * How big the screen was. The file does not say, so: this screen as it is held now, else turned, whichever everything
     * drawn fits on; a drawing from a bigger screen gets a page that holds it.
     */
    fun pageSize(screenW: Int, screenH: Int, reachX: Float, reachY: Float): Pair<Int, Int> {
        fun fits(w: Int, h: Int) = reachX <= w + SLACK && reachY <= h + SLACK
        val sw = screenW.coerceIn(1, MAX_SIDE)
        val sh = screenH.coerceIn(1, MAX_SIDE)
        if (fits(sw, sh)) return sw to sh
        if (fits(sh, sw)) return sh to sw
        val wide = reachX > reachY
        fun grown(side: Int, reach: Float) = max(side, ceil(min(reach, MAX_SIDE.toFloat())).toInt())
        return grown(if (wide) max(sw, sh) else min(sw, sh), reachX) to grown(if (wide) min(sw, sh) else max(sw, sh), reachY)
    }

    private fun tilesAcross(px: Int) = (px + TILE_SIZE - 1) / TILE_SIZE

    /** One layer's paint: who draws it, on what size of page, where that page stands (in tiles), and which tiles have paint. */
    private class Sheet(val painter: ScreenDrawings.Painter?, val fill: Int, val w: Int, val h: Int, val tx: Int, val ty: Int) {
        val keys = ArrayList<String>()

        /** The page's pixels as the archive keeps them: premultiplied R G B A, top row first. */
        fun pixels(): ByteArray {
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                if (fill != 0) picture.eraseColor(fill)
                painter?.draw(Canvas(picture))
                return ByteArray(w * h * 4).also { picture.copyPixelsToBuffer(ByteBuffer.wrap(it)) }
            } finally { picture.recycle() }
        }

        /** Whether the page's tile [cx], [cy] has anything in it. */
        fun painted(pixels: ByteArray, cx: Int, cy: Int): Boolean {
            val x0 = cx * TILE_SIZE
            val x1 = min(w, x0 + TILE_SIZE)
            // premultiplied: a pixel with no alpha has no colour either
            for (y in cy * TILE_SIZE until min(h, (cy + 1) * TILE_SIZE)) for (x in x0 until x1)
                if (pixels[(y * w + x) * 4 + 3].toInt() != 0) return true
            return false
        }

        fun tile(pixels: ByteArray, key: String): ByteArray {
            val cut = key.indexOf('_')
            val x0 = (key.substring(0, cut).toInt() - tx) * TILE_SIZE
            val y0 = (key.substring(cut + 1).toInt() - ty) * TILE_SIZE
            val out = ByteArray(TILE_BYTES)
            for (row in 0 until min(TILE_SIZE, h - y0))
                System.arraycopy(pixels, ((y0 + row) * w + x0) * 4, out, row * TILE_SIZE * 4, min(TILE_SIZE, w - x0) * 4)
            return out
        }
    }

    /** Every tile, painted when the save asks for it: one layer's page of pixels is all that is held, however many there are. */
    private class Paint(private val sheets: Map<Pair<String, String>, Sheet>) :
        AbstractMap<Triple<String, String, String>, ByteArray>(), TileStream<Triple<String, String, String>> {
        private val all: Set<Triple<String, String, String>> =
            sheets.flatMapTo(LinkedHashSet()) { (at, s) -> s.keys.map { Triple(at.first, at.second, it) } }
        private var held: Pair<Pair<String, String>, ByteArray>? = null

        override val keys: Set<Triple<String, String, String>> get() = all
        override val size: Int get() = all.size
        override fun containsKey(key: Triple<String, String, String>) = key in all
        override fun get(key: Triple<String, String, String>): ByteArray? = if (key in all) take(key) else null
        override fun sizeOf(key: Triple<String, String, String>): Int? = if (key in all) TILE_BYTES else null
        override fun take(key: Triple<String, String, String>): ByteArray {
            val at = key.first to key.second
            val sheet = sheets.getValue(at)
            held?.takeIf { it.first == at }?.let { return sheet.tile(it.second, key.third) }
            held = null   // let go of the last page before the next is painted
            return sheet.tile(sheet.pixels().also { held = at to it }, key.third)
        }
        override fun finished() { held = null }

        override val entries: Set<Map.Entry<Triple<String, String, String>, ByteArray>> =
            object : AbstractSet<Map.Entry<Triple<String, String, String>, ByteArray>>() {
                override val size: Int get() = all.size
                override fun iterator(): Iterator<Map.Entry<Triple<String, String, String>, ByteArray>> =
                    all.asSequence().map { java.util.AbstractMap.SimpleImmutableEntry(it, take(it)) }.iterator()
            }
    }

    private class Sketch(val board: Board, val layers: List<Layer>, val active: String, val sheets: Map<Pair<String, String>, Sheet>)

    /** The drawing as JoyBrush keeps it. Throws [Refused] with words for the person when there is nothing to make. */
    fun contents(read: ScreenDrawings.Read, name: String, screenW: Int, screenH: Int, room: Room,
                 ids: () -> String = { UUID.randomUUID().toString() }): Made {
        if (read.pages.none { p -> p.layers.any { it.things > 0 } })
            throw Refused(if (read.damaged > 0 || read.cutShort) DAMAGED else EMPTY)
        val n = read.pages.size
        val current = read.currentPage.coerceIn(0, n - 1)
        val sizes = read.pages.map { pageSize(screenW, screenH, it.reachX, it.reachY) }
        // Boards stand apart by at least a quarter of a tile, each on tiles of its own.
        val stepX = tilesAcross(sizes.maxOf { it.first } + TILE_SIZE / 4)
        val stepY = tilesAcross(sizes.maxOf { it.second } + TILE_SIZE / 4)
        val columns = ceil(sqrt(n.toDouble())).toInt()

        fun sketch(i: Int): Sketch {
            val page = read.pages[i]
            val (w, h) = sizes[i]
            val tx = i % columns * stepX
            val ty = i / columns * stepY
            val sheets = LinkedHashMap<Pair<String, String>, Sheet>()
            fun layer(called: String, visible: Boolean, locked: Boolean, opacity: Float, painter: ScreenDrawings.Painter?, fill: Int): Layer {
                val id = ids()
                val cel = ids()
                val sheet = Sheet(painter, fill, w, h, tx, ty)
                if (painter != null || fill != 0) {
                    val px = sheet.pixels()
                    for (cy in 0 until tilesAcross(h)) for (cx in 0 until tilesAcross(w))
                        if (sheet.painted(px, cx, cy)) sheet.keys += DocOps.key(tx + cx, ty + cy)
                }
                sheets[id to cel] = sheet
                return Layer(id = id, name = if (n > 1) "$called · ${page.name}" else called, kind = LayerKind.PAINT,
                    visible = visible, locked = locked, opacity = opacity, cels = listOf(Cel(id = cel, tiles = sheet.keys)))
            }
            val own = page.layers.map { layer(it.name, it.visible, it.locked, it.opacity.coerceIn(0f, 1f), it.painter.takeIf { _ -> it.things > 0 }, 0) }
                .ifEmpty { listOf(layer("Layer 1", true, false, 1f, null, 0)) }
            val under = if (page.board == 0) emptyList()
                else listOf(layer(if (page.board == android.graphics.Color.BLACK) "Black board" else "White board", true, true, 1f, null, page.board))
            return Sketch(Board(id = ids(), name = page.name, kind = BoardKind.CANVAS, rect = RectPx(tx * TILE_SIZE, ty * TILE_SIZE, w, h)),
                under + own, (own.getOrNull(page.activeLayer) ?: own.last()).id, sheets)
        }

        // The page the person was on is always among them; the others follow in order as long as there is room.
        val made = java.util.TreeMap<Int, Sketch>()
        var layers = 0
        var tiles = 0
        for (i in listOf(current) + (0 until n).filter { it != current }) {
            val s = sketch(i)
            val t = s.sheets.values.sumOf { it.keys.size }
            if (layers + s.layers.size > room.layers || tiles + t > room.tiles) {
                // One page may have more layers than a new drawing is given; more paint than the phone holds it may not.
                if (made.isNotEmpty()) break
                if (t > room.tiles) throw Refused(TOO_BIG)
            }
            made[i] = s
            layers += s.layers.size
            tiles += t
        }
        val doc = JbDocument(id = "jb-" + ids(), name = name,
            paper = Paper(screenTransparent = made.keys.any { read.pages[it].board == 0 }),
            boards = made.values.map { it.board }, layers = made.values.flatMap { it.layers },
            activeLayerId = made.getValue(current).active, activeBoardId = made.getValue(current).board.id)
        val sheets = LinkedHashMap<Pair<String, String>, Sheet>()
        for (s in made.values) sheets.putAll(s.sheets)
        return Made(JbContents(doc, Paint(sheets), emptyMap(), null), made.size, n)
    }

    /** What to tell the person once the copy is open; null when all of it is there. */
    fun note(read: ScreenDrawings.Read, made: Made): String? = when {
        made.pages < made.ofPages -> "${made.pages} of its ${made.ofPages} pages fit on this phone at once. All of them are still in the screen drawing."
        read.cutShort -> "The end of that screen drawing is damaged. This is everything that could be read."
        read.damaged == 1 -> "One thing in that screen drawing was damaged and is left out."
        read.damaged > 1 -> "${read.damaged} things in that screen drawing were damaged and are left out."
        else -> null
    }

    /** What this phone can hold in one drawing: the layers and paint JoyBrush itself goes by, with a quarter left to paint on. */
    private fun roomOn(context: Context, screenW: Int, screenH: Int): Room {
        val info = android.app.ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(info)
        return Room(LayerBudget.maxLayers(info.totalMem, screenW, screenH),
            LayerBudget.reopenPictureLimit(Runtime.getRuntime().maxMemory()) * 3 / 4)
    }

    /** The whole screen, bars and all, as it is held now. */
    fun screen(context: Context): Pair<Int, Int> {
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    /**
     * A copy of the screen drawing [open] gives, on the Library's list under [name] (null: the drawing's own name).
     * Throws [Refused] with words for the person; then nothing was made.
     */
    @JvmStatic fun bringIn(context: Context, name: String?, open: () -> InputStream): Opened {
        val (w, h) = screen(context)
        try {
            val read = try { open().use { ScreenDrawings.read(it) } } catch (e: Exception) {
                android.util.Log.w("JoyBrushScreen", "screen drawing not read", e)
                throw Refused(DAMAGED)
            }
            val called = ScreenDrawings.plainName(name ?: read.name ?: "")
            val made = contents(read, called, w, h, roomOn(context, w, h))
            val intent = SizedDrawing.save(context, made.contents, called) ?: throw Refused(NOT_MADE)
            // Its pages lie beside each other: it opens on the one it was left on, the one its picture in the list shows.
            made.contents.doc.let { d -> d.boards.firstOrNull { it.id == d.activeBoardId }?.rect }?.let {
                intent.putExtra(EXTRA_LOOK_AT, intArrayOf(it.x, it.y, it.w, it.h)) }
            return Opened(intent, note(read, made))
        } catch (e: OutOfMemoryError) {
            android.util.Log.w("JoyBrushScreen", "screen drawing too big for the memory there is", e)
            throw Refused(TOO_BIG)
        }
    }

    /** The page [read] was left on (else the first with something on it) as a small picture, its longer side [side] px; null when it is empty. */
    fun preview(read: ScreenDrawings.Read, screenW: Int, screenH: Int, side: Int): Bitmap? {
        fun ScreenDrawings.Page.drawnOn() = layers.any { it.visible && it.things > 0 }
        val page = read.pages.getOrNull(read.currentPage)?.takeIf { it.drawnOn() } ?: read.pages.firstOrNull { it.drawnOn() } ?: return null
        val (w, h) = pageSize(screenW, screenH, page.reachX, page.reachY)
        val scale = side.toFloat() / max(w, h)
        val out = Bitmap.createBitmap(max(1, (w * scale).toInt()), max(1, (h * scale).toInt()), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(if (page.board != 0) page.board else android.graphics.Color.GRAY)
        canvas.scale(scale, scale)
        for (l in page.layers) if (l.visible && l.things > 0) {
            // a layer of its own, or its eraser would rub out what is under it too
            val hold = canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (l.opacity * 255).toInt())
            l.painter.draw(canvas)
            canvas.restoreToCount(hold)
        }
        return out
    }

    /** Board [index] of a saved drawing as JoyBrush shows it, without its paper: what a check holds beside the original. */
    @JvmStatic fun boardPicture(file: File, index: Int): Bitmap = opened(file) { c ->
        val r = c.doc.boards[index].rect
        val px = RegionRenderer.render(c.doc, TileSource { l, cel, tx, ty -> c.tiles[Triple(l, cel, DocOps.key(tx, ty))] }, r, null, null)
        fun at(i: Int) = px[i].toInt() and 0xFF
        val argb = IntArray(r.w * r.h) { (at(it * 4 + 3) shl 24) or (at(it * 4) shl 16) or (at(it * 4 + 1) shl 8) or at(it * 4 + 2) }
        Bitmap.createBitmap(argb, r.w, r.h, Bitmap.Config.ARGB_8888)
    }

    /** The boards and, bottom first, the layers of a saved drawing in words, for the same check. */
    @JvmStatic fun describe(file: File): String = opened(file) { c ->
        c.doc.boards.joinToString("|") { "${it.name} ${it.rect.w}x${it.rect.h}" } + c.doc.layers.joinToString("") {
            "\n${it.name} ${Math.round(it.opacity * 100)}%${if (it.visible) "" else " hidden"}${if (it.locked) " locked" else ""}" }
    }

    private fun <T> opened(file: File, use: (JbContents) -> T): T {
        val c = JbArchive.openDeferringMedia(file)
        try { return use(c) } finally { (c.tiles as? java.io.Closeable)?.close(); (c.mediaTiles as? java.io.Closeable)?.close() }
    }
}
