package cc.joycreator.joybrush.android

import android.content.Context
import android.os.Looper
import cc.joycreator.joybrush.android.board.DocBoardFiles
import cc.joycreator.joybrush.core.doc.AnimationBoardOps
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.BoardNames
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionChange
import cc.joycreator.joybrush.core.doc.SpriteGrid
import java.util.Locale
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Joybot's hands on a drawing's BOARDS (image, animation, sprite, tile and document boards): making, naming, sizing, moving, locking, copying,
 * joining and removing them, as the Boards menu does. Sizes are pixels, places percent of the page. Not for the main thread.
 */
object JoybotBoards {

    const val KNOWN = "new image|animation|sprite|tile|document <name> [640x480] [at x,y] [grid 4x2], select <board>, rename <board> to <name>," +
        " size <board> to 640x480, place <board> at x,y, grid <board> 4x2, tile <board> on|off, lock <board>, unlock <board>, copy <board>, join <board> with <board>, delete <board>"

    @JvmStatic
    fun deletes(lines: List<String>): List<String> = lines.map { it.trim() }.filter { Regex("(?i)^(delete|remove)\\b").containsMatchIn(it) }

    /** The boards the "delete" lines mean, for the question to the person. */
    @JvmStatic
    fun deleteNames(lines: List<String>): String = try {
        JoybotHands.onUi(null, group = false) { e -> deletes(lines).joinToString(", ") { "the board “${find(e, it.substringAfter(' ', "")).name}”" } }
    } catch (_: HandsException) { "that board" }

    @JvmStatic @Throws(HandsException::class)
    fun run(context: Context, lines: List<String>, token: String?): String {
        check(Looper.myLooper() != Looper.getMainLooper()) { "not on the main thread" }
        val done = ArrayList<String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            done.add(try { one(context, line, token) } catch (x: HandsException) {
                throw if (done.isEmpty()) x else HandsException("${x.message} (Done before that: ${done.joinToString(" ")})")
            })
        }
        if (done.isEmpty()) throw HandsException("Say what to do: $KNOWN.")
        return done.joinToString("\n")
    }

    private fun one(context: Context, line: String, token: String?): String {
        val verb = line.substringBefore(' ').lowercase(Locale.US)
        val rest = line.substringAfter(' ', "").trim()
        if (verb == "new" || verb == "add") return make(context, rest, token)
        if (verb == "select") {
            val b = JoybotHands.onUi(null, group = false) { e -> find(e, rest).also { select(e, it.id) } }
            return "“${b.name}” is selected."
        }
        if (verb == "copy" || verb == "duplicate") {
            val id = UUID.randomUUID().toString()
            val was = JoybotHands.onUi(token) { e ->
                val b = find(e, rest)
                if (b.kind == BoardKind.ANIMATION) {
                    val x = (b.rect.x.toLong() + b.rect.w + 32).coerceAtMost(Int.MAX_VALUE.toLong() - b.rect.w).toInt()
                    e.canvas.editBoards { AnimationBoardOps.duplicate(it, b.id, x, b.rect.y, ids(id)) }
                } else e.canvas.editBoards { BoardDocumentOps.duplicatePassive(it, b.id, ids(id)) }
                b.name
            }
            return "Copied “$was”" + (chosen(id)?.let { " as “$it”" } ?: "") + "."
        }
        return JoybotHands.onUi(token) { e -> change(e, verb, rest, line) }
    }

    private fun change(e: JoybotEnv, verb: String, rest: String, line: String): String {
        val c = e.canvas
        when (verb) {
            "rename" -> {
                val m = Regex("(?i)^(.*?)\\s*(?:\\bto|\\bas)\\s+(.+)$").find(rest) ?: throw HandsException("Say it as: rename <board> to <new name>.")
                val b = find(e, m.groupValues[1]); val name = JoybotAsk.unquote(m.groupValues[2])
                c.editBoards { RegionChange(BoardDocumentOps.rename(it, b.id, name)) }
                return "The board “${b.name}” is called “$name” now."
            }
            "size", "resize" -> {
                val m = SIZE.find(rest) ?: throw HandsException("Say it as: size <board> to 640x480 (pixels).")
                val b = find(e, rest.substring(0, m.range.first).replace(Regex("(?i)\\s*\\bto\\s*$"), ""))
                val w = m.groupValues[1].toInt(); val h = m.groupValues[2].toInt()
                resize(e, b, b.rect.copy(w = w, h = h))
                return "“${b.name}” is $w×$h pixels" + (if (b.kind == BoardKind.SPRITE) ", or the nearest its cells fit." else ".")
            }
            "place", "move" -> {
                val m = Regex("(?i)^(.*?)\\s*(?:\\bat|\\bto)\\s+(-?[\\d.]+)\\s*,\\s*(-?[\\d.]+)$").find(rest)
                    ?: throw HandsException("Say it as: place <board> at x,y (its top left corner, percent of the page).")
                val b = find(e, m.groupValues[1])
                val (x, y) = JoybotPaint.at(c, m.groupValues[2].toFloat(), m.groupValues[3].toFloat())
                val to = b.rect.copy(x = x.roundToInt(), y = y.roundToInt())
                if (b.kind == BoardKind.ANIMATION) c.editBoards { AnimationBoardOps.moveAll(it, b.id, to.x, to.y) }
                else c.editBoards { RegionChange(BoardDocumentOps.move(it, b.id, to.x, to.y)) }
                return "Moved “${b.name}” to ${m.groupValues[2]},${m.groupValues[3]}% of the page" + (if (b.kind == BoardKind.ANIMATION) ", its frames with it." else ".")
            }
            "grid" -> {
                val m = SIZE.find(rest) ?: throw HandsException("Say it as: grid <board> 4x2 (columns by rows).")
                val b = find(e, rest.substring(0, m.range.first).replace(Regex("(?i)\\s*\\bto\\s*$"), "")) { it.kind == BoardKind.SPRITE }
                val g = b.grid ?: throw HandsException("“${b.name}” isn't a sprite board, so it has no cells.")
                val cols = m.groupValues[1].toInt(); val rows = m.groupValues[2].toInt()
                if (cols !in 1..64 || rows !in 1..64) throw HandsException("A sprite board has 1 to 64 columns and rows.")
                c.editBoards { RegionChange(BoardDocumentOps.setSpriteGrid(it, b.id, SpriteGrid(cols, rows, maxOf(1, b.rect.w / cols), maxOf(1, b.rect.h / rows)))) }
                return "“${b.name}” has $cols×$rows cells now (it had ${g.cols}×${g.rows}). The picture itself didn't move."
            }
            "lock", "unlock" -> {
                val b = find(e, rest)
                c.editBoards { RegionChange(BoardDocumentOps.setLocked(it, b.id, verb == "lock")) }
                return "“${b.name}” is ${if (verb == "lock") "locked: it can't be moved or resized" else "unlocked"}."
            }
            "tile" -> {
                val off = Regex("(?i)\\s*\\boff$").containsMatchIn(rest)
                val b = find(e, rest.replace(Regex("(?i)\\s*\\b(on|off)$"), "")) { it.kind == BoardKind.CANVAS }
                if (b.kind != BoardKind.CANVAS) throw HandsException("Only an image board repeats its edges.")
                val boards = JoybotAsk.more(e).boards ?: throw HandsException("The boards aren't ready yet; try again in a moment.")
                boards.tile(if (off) null else b.id)
                return if (off) "Strokes stop at the edges of “${b.name}” as usual again." else "“${b.name}” is a tile now: a stroke over one edge comes in at the other. Realistic pencil, watercolour and oil don't wrap."
            }
            "join", "combine" -> {
                val m = Regex("(?i)^(.+?)\\s+(?:with|and|to)\\s+(.+)$").find(rest) ?: throw HandsException("Say it as: join <animation board> with <animation board>.")
                val a = find(e, m.groupValues[1]); val b = find(e, m.groupValues[2])
                if (a.kind != BoardKind.ANIMATION || b.kind != BoardKind.ANIMATION || a.id == b.id) throw HandsException("Two different animation boards can be joined.")
                c.editBoards { AnimationBoardOps.combine(it, a.id, b.id) { UUID.randomUUID().toString() } }
                return "“${a.name}” and “${b.name}” are one animation now. Undo parts them."
            }
            "delete", "remove" -> {
                val b = find(e, rest)
                c.editBoards { if (b.kind == BoardKind.ANIMATION) AnimationBoardOps.remove(it, b.id) else RegionChange(BoardDocumentOps.remove(it, b.id)) }
                return "Removed the board “${b.name}”" + (if (b.kind == BoardKind.ANIMATION) "; the frame you were on stays on the page" else "; its picture stays on the page") + ". Undo brings it back."
            }
        }
        throw HandsException("I don't know “$line”. Board commands: $KNOWN.")
    }

    private fun resize(e: JoybotEnv, b: Board, to: RectPx) =
        if (b.kind == BoardKind.ANIMATION) e.canvas.editBoards { AnimationBoardOps.resize(it, b.id, to) }
        else e.canvas.editBoards { RegionChange(BoardDocumentOps.resize(it, b.id, to)) }

    // ------------------------------------------------------------------ making one

    private fun make(context: Context, rest: String, token: String?): String {
        val kindWord = rest.substringBefore(' ').lowercase(Locale.US)
        val kind = when (kindWord) {
            "image", "picture", "tile" -> BoardKind.CANVAS
            "animation" -> BoardKind.ANIMATION
            "sprite" -> BoardKind.SPRITE
            "document", "page", "text" -> BoardKind.DOCUMENT
            else -> throw HandsException("Which kind? new image, animation, sprite, tile or document, then its name.")
        }
        var left = rest.substringAfter(' ', "").replace(Regex("(?i)^board\\b"), "").trim()
        fun take(r: Regex): MatchResult? = r.find(left)?.also { left = left.removeRange(it.range).trim() }
        val grid = take(Regex("(?i)\\bgrid\\s+(\\d+)\\s*[x×]\\s*(\\d+)"))?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        val at = take(Regex("(?i)\\bat\\s+(-?[\\d.]+)\\s*,\\s*(-?[\\d.]+)"))?.let { it.groupValues[1].toFloat() to it.groupValues[2].toFloat() }
        val size = take(SIZE)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        val asked = JoybotAsk.unquote(left)
        val page = if (kind == BoardKind.DOCUMENT) document(context, asked) else null
        val id = UUID.randomUUID().toString()
        val said = JoybotHands.onUi(token) { e ->
            val c = e.canvas
            val p = c.pageRect
            val side = maxOf(64, min(p.w, p.h) / 2)
            var w = size?.first ?: side; var h = size?.second ?: if (kind == BoardKind.DOCUMENT) side * 4 / 3 else side
            if (w !in 1..MAX_SIDE || h !in 1..MAX_SIDE) throw HandsException("A board is 1 to $MAX_SIDE pixels a side.")
            val cells = grid ?: (1 to 1)
            if (kind == BoardKind.SPRITE) {
                if (cells.first !in 1..64 || cells.second !in 1..64) throw HandsException("A sprite board has 1 to 64 columns and rows.")
                w = maxOf(1, w / cells.first) * cells.first; h = maxOf(1, h / cells.second) * cells.second   // whole cells
            }
            val corner = at?.let { JoybotPaint.at(c, it.first, it.second) }
            val rect = RectPx(corner?.first?.roundToInt() ?: (p.x + (p.w - w) / 2), corner?.second?.roundToInt() ?: (p.y + (p.h - h) / 2), w, h)
            val names = c.boardDocument?.boards.orEmpty().map { it.name }
            val name = BoardNames.free(asked.ifEmpty { kindWord.replaceFirstChar { it.uppercase(Locale.US) } }, names)
            c.editBoards { d: JbDocument ->
                when (kind) {
                    BoardKind.CANVAS -> BoardDocumentOps.createImage(d, name, rect, ids(id))
                    BoardKind.ANIMATION -> BoardDocumentOps.createAnimation(d, name, rect, ids(id))
                    BoardKind.SPRITE -> BoardDocumentOps.createSprite(d, name, rect, SpriteGrid(cells.first, cells.second, w / cells.first, h / cells.second), ids(id))
                    else -> BoardDocumentOps.createDocument(d, DocBoardFiles.title(page!!.first), rect, page.first, page.second, ids(id))
                }
            }
            when (kind) {
                BoardKind.ANIMATION -> "Made the animation board “$name” ($w×$h px) with one frame; the layer you paint on moves in it."
                BoardKind.SPRITE -> "Made the sprite board “$name” ($w×$h px, ${cells.first}×${cells.second} cells)."
                BoardKind.DOCUMENT -> "Put the document “${DocBoardFiles.title(page!!.first)}” on a board ($w×$h px)."
                else -> "Made the ${if (kindWord == "tile") "tile" else "image"} board “$name” ($w×$h px)."
            }
        }
        chosen(id)
        if (kindWord == "tile") JoybotHands.onUi(null, group = false) { e -> JoybotAsk.more(e).boards?.tile(id) }
        return said
    }

    /** The document in the Joy folder that [name] means: where it is and its words. */
    private fun document(context: Context, name: String): Pair<String, String> {
        val all = DocBoardFiles.list(context, scan = true) ?: throw HandsException("There is no Joy Creator folder yet, so there are no documents to show.")
        val q = name.lowercase(Locale.US).removeSuffix(".md").removeSuffix(".txt")
        val hit = all.firstOrNull { DocBoardFiles.title(it).lowercase(Locale.US) == q } ?: all.filter { q.isNotEmpty() && DocBoardFiles.title(it).lowercase(Locale.US).contains(q) }.singleOrNull()
            ?: throw HandsException(if (all.isEmpty()) "There are no documents in the Joy Creator folder yet." else
                "Which document? In the folder: ${all.take(20).joinToString { DocBoardFiles.title(it) }}${if (all.size > 20) " and ${all.size - 20} more" else ""}.")
        return hit to (DocBoardFiles.read(context, hit) ?: throw HandsException("“${DocBoardFiles.title(hit)}” couldn't be read."))
    }

    // ------------------------------------------------------------------ helpers

    /** The board made as [id] is the selected one from now on; its name, or null when it isn't there. */
    private fun chosen(id: String): String? = JoybotAsk.answer<String> { e, done ->
        val b = e.canvas.boardDocument?.boards?.firstOrNull { it.id == id }
        if (b != null) select(e, id)
        done(b?.name)
    }

    private fun select(e: JoybotEnv, id: String) { JoybotAsk.more(e).boards?.select(id) }

    private fun find(e: JoybotEnv, ref: String, fits: (Board) -> Boolean = { true }): Board = JoybotAsk.board(
        e.canvas.boardDocument ?: throw HandsException("The boards are still opening; try again in a moment."), e.selectedBoardId(),
        ref.replace(Regex("(?i)^(the\\s+)?board\\b"), "").trim(), fits)

    /** The first id asked for is [first] (the board's own), the rest are new. */
    private fun ids(first: String): () -> String {
        var used = false
        return { if (used) UUID.randomUUID().toString() else { used = true; first } }
    }

    private val SIZE = Regex("(\\d+)\\s*[x×]\\s*(\\d+)")
    private const val MAX_SIDE = 8192

    /** ", 640×480 px at 10,20%, locked, …" for the drawing read in words. */
    internal fun inWords(b: Board, page: RectPx): String = buildString {
        append(", ").append(b.rect.w).append("×").append(b.rect.h).append(" px")
        if (page.w > 0 && page.h > 0) append(" at ").append(Math.round((b.rect.x - page.x) * 100f / page.w)).append(",").append(Math.round((b.rect.y - page.y) * 100f / page.h)).append("%")
        b.grid?.let { append(", ").append(it.cols).append("×").append(it.rows).append(" cells") }
        if (b.locked) append(", locked")
        if (b.kind == BoardKind.ANIMATION) {
            if (b.end != "loop") append(", at its end: ").append(b.end)
            val held = b.frames.withIndex().filter { it.value.holdFrames > 1 || it.value.tween }.take(12)
            if (held.isNotEmpty()) append(", held: ").append(held.joinToString { (i, f) -> "${i + 1} for ${f.holdFrames}${if (f.tween) " (tween)" else ""}" })
        }
    }
}
