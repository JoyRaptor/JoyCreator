package cc.joycreator.joybrush.core.doc

import cc.joycreator.joybrush.core.sprite.SpriteGridMath

/** Immutable board edits. Passive boards never move or duplicate paint. */
object BoardDocumentOps {
    /** Sprite frames describe the shared canvas; changing their grid never moves or deletes artwork. */
    fun setSpriteGrid(doc: JbDocument, boardId: String, grid: SpriteGrid): JbDocument =
        update(doc, boardId) {
            if (it.kind != BoardKind.SPRITE) throw DocException("Only a Sprite board has a cell grid")
            geometryAllowed(it)
            val rect = cc.joycreator.joybrush.core.sprite.SpriteGridMath.fitRect(it.rect, grid)
            checkRect(rect); checkGrid(rect, grid)
            it.copy(rect = rect, grid = grid)
        }

    fun createImage(doc: JbDocument, name: String, rect: RectPx, ids: () -> String): RegionChange =
        createPassive(doc, name, rect, BoardKind.CANVAS, null, ids)

    fun createSprite(doc: JbDocument, name: String, rect: RectPx, grid: SpriteGrid, ids: () -> String): RegionChange =
        createPassive(doc, name, rect, BoardKind.SPRITE, grid, ids)

    /**
     * A new Animation board (a clip, ANIMATION_CLIPS C2) animates only the active layer (or [animate] when given); every
     * other layer is still there and its pixels stay on the shared canvas. "Animates in this board" adds more layers.
     */
    fun createAnimation(doc: JbDocument, name: String, rect: RectPx, ids: () -> String): RegionChange =
        createAnimation(doc,name,rect,ids,(doc.activeLayerId ?: doc.layers.lastOrNull()?.id)?.let { setOf(it) })

    fun createAnimation(doc: JbDocument, name: String, rect: RectPx, ids: () -> String, animate: Set<String>?): RegionChange {
        checkRect(rect)
        checkName(name)
        return RegionDocumentOps.create(doc, name.trim(), rect, ids, animate)
    }

    fun rename(doc: JbDocument, boardId: String, name: String): JbDocument {
        checkName(name)
        return update(doc, boardId) { it.copy(name = name.trim()) }
    }

    fun select(doc: JbDocument, boardId: String?): JbDocument {
        valid(doc)
        if (boardId != null) board(doc, boardId)
        return checked(doc.copy(activeBoardId = boardId))
    }

    fun setLocked(doc: JbDocument, boardId: String, locked: Boolean): JbDocument =
        update(doc, boardId) { it.copy(locked = locked) }

    /** ANIMATION_CLIPS C3: what the clip does when it reaches its last frame (a [BoardEnd] word), saved with the drawing. */
    fun setEnd(doc: JbDocument, boardId: String, end: String): JbDocument {
        require(end in BoardEnd.ALL) { "unknown end behaviour $end" }
        return update(doc.copy(version=maxOf(doc.version,12)), boardId) { it.copy(end = end) }
    }

    /** DOC-1i (E1): an animation board plays only while held (UI hidden), or a tap starts and stops it. One undo step. */
    fun setHoldToPlay(doc: JbDocument, boardId: String, on: Boolean): JbDocument {
        if (board(doc, boardId).kind != BoardKind.ANIMATION) throw DocException("Only an animation board plays while held")
        return update(if (on) doc.copy(version = maxOf(doc.version, HOLD_PLAY_DOC_VERSION)) else doc, boardId) { it.copy(holdToPlay = on) }
    }

    /** Typing dimensions anchors the top-left, per H1. */
    fun resizeTyped(doc: JbDocument, boardId: String, width: Int, height: Int): JbDocument {
        val rect = board(doc, boardId).rect.copy(w = width, h = height)
        return resize(doc, boardId, rect)
    }

    /**
     * Resize the complete board in one metadata edit. Sprite counts stay fixed; each cell edge
     * snaps to the nearest whole pixel using the existing drag maths and its 1..MAX_CELL_PX clamp.
     * A changed left/top with an unchanged opposite edge identifies a left/top handle: snapping
     * keeps that right/bottom edge fixed. Other changes anchor the requested top-left.
     * No layer, cel, stroke or pixel address changes. Animation needs a content transaction.
     */
    fun resize(doc: JbDocument, boardId: String, requestedRect: RectPx): JbDocument =
        update(doc, boardId) {
            geometryAllowed(it)
            checkRect(requestedRect)
            if (it.kind != BoardKind.SPRITE) return@update it.copy(rect = requestedRect)
            val previous = requireNotNull(it.grid)
            if (previous.cols.toLong() * previous.rows > SpriteGridMath.MAX_CELLS) {
                throw DocException("This Sprite grid has too many cells to resize")
            }
            val previousFit = SpriteGridMath.fitRect(it.rect, previous)
            val grid = SpriteGridMath.dragEdge(previous, SpriteGridMath.Edge.CORNER,
                (requestedRect.w.toLong() - previousFit.w).toFloat(),
                (requestedRect.h.toLong() - previousFit.h).toFloat())
            val fit = SpriteGridMath.fitRect(requestedRect, grid)
            val right = requestedRect.x.toLong() + requestedRect.w
            val bottom = requestedRect.y.toLong() + requestedRect.h
            val x = if (requestedRect.x != it.rect.x && right == it.rect.x.toLong() + it.rect.w)
                right - fit.w else requestedRect.x.toLong()
            val y = if (requestedRect.y != it.rect.y && bottom == it.rect.y.toLong() + it.rect.h)
                bottom - fit.h else requestedRect.y.toLong()
            if (x !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() || y !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                throw DocException("Board bounds must contain addressable pixels")
            }
            val rect = fit.copy(x = x.toInt(), y = y.toInt())
            checkRect(rect); checkGrid(rect, grid)
            it.copy(rect = rect, grid = grid)
        }

    fun move(doc: JbDocument, boardId: String, x: Int, y: Int): JbDocument =
        update(doc, boardId) {
            geometryAllowed(it)
            val rect = it.rect.copy(x = x, y = y)
            checkRect(rect)
            it.copy(rect = rect)
        }

    /** A numbered passive frame over the same canvas; no copy of its artwork. */
    fun duplicatePassive(doc: JbDocument, boardId: String, ids: () -> String): RegionChange {
        valid(doc)
        val source = board(doc, boardId)
        if (source.kind != BoardKind.CANVAS && source.kind != BoardKind.SPRITE) {
            throw DocException("Animation duplication needs a region pixel transaction")
        }
        val names = doc.boards.mapTo(HashSet()) { it.name }
        var number = 2
        while ("${source.name} $number" in names) number++
        val copy = source.copy(id = freshId(doc, ids), name = "${source.name} $number")
        return RegionChange(checked(doc.copy(boards = doc.boards + copy, activeBoardId = copy.id)))
    }

    /** Removing an animation board requires flattening its selected frame first. */
    fun remove(doc: JbDocument, boardId: String): JbDocument {
        valid(doc)
        val source = board(doc, boardId)
        if (source.kind == BoardKind.ANIMATION) throw DocException("Remove animation with a region pixel transaction")
        val remaining = doc.boards.filterNot { it.id == boardId }
        if (remaining.isEmpty()) throw DocException("Keep at least one board")
        if (source.kind == BoardKind.CANVAS && remaining.none { it.kind == BoardKind.CANVAS }) {
            throw DocException("Keep at least one Image board for the canvas")
        }
        return checked(doc.copy(boards = remaining,
            activeBoardId = if (doc.activeBoardId == boardId) remaining.first().id else doc.activeBoardId))
    }

    /** K10: arm alone does not change the saved icon; the first wrapped stroke does. */
    fun markWrappedStroke(doc: JbDocument, boardId: String): JbDocument =
        update(doc, boardId) {
            if (it.kind != BoardKind.CANVAS) throw DocException("Only an Image board can tile")
            it.copy(tiled = true)
        }

    /**
     * DOC-1h: a document board showing [path] ([text] is the copy read now). It starts locked (the owner's Lock: a finger
     * scrolls it) at the top of the page. One undo step, like any new board.
     */
    fun createDocument(doc: JbDocument, name: String, rect: RectPx, path: String, text: String, ids: () -> String,
                       look: String = BoardDoc.DEFAULT_LOOK): RegionChange {
        valid(doc); checkName(name); checkRect(rect)
        val added = Board(freshId(doc, ids), name.trim(), BoardKind.DOCUMENT, rect, locked = true,
            doc = BoardDoc(path = path, text = text, look = look.ifBlank { BoardDoc.DEFAULT_LOOK }))
        return RegionChange(checked(doc.copy(version = maxOf(doc.version, DOC_VERSION), boards = doc.boards + added, activeBoardId = added.id)))
    }

    /** How far down the page shows ([scroll] page px, kept within 0..[maxScroll]). A view change, not an undo step. */
    fun setDocScroll(doc: JbDocument, boardId: String, scroll: Float, maxScroll: Float): JbDocument =
        updateDoc(doc, boardId) { it.copy(scroll = DocBoardScroll.clamp(scroll, maxScroll)) }

    /** Collapse to the small document icon, or open it again. A view change, not an undo step. */
    fun setCollapsed(doc: JbDocument, boardId: String, collapsed: Boolean): JbDocument =
        updateDoc(doc, boardId) { it.copy(collapsed = collapsed) }

    /** The document look (one of the five ids, or an imported theme's key); blank reads as Clean dark. */
    fun setDocLook(doc: JbDocument, boardId: String, look: String): JbDocument =
        updateDoc(doc, boardId) { it.copy(look = look.ifBlank { BoardDoc.DEFAULT_LOOK }) }

    /** Another file on the board, from its top; the same file's words read again keep their place. */
    fun setDocFile(doc: JbDocument, boardId: String, path: String, text: String): JbDocument =
        updateDoc(doc, boardId) { if (it.path == path) it.copy(text = text) else it.copy(path = path, text = text, scroll = 0f) }

    private fun updateDoc(doc: JbDocument, boardId: String, edit: (BoardDoc) -> BoardDoc): JbDocument =
        update(doc, boardId) {
            val page = it.doc
            if (it.kind != BoardKind.DOCUMENT || page == null) throw DocException("Only a Document board shows a page")
            it.copy(doc = edit(page))
        }

    private fun createPassive(doc: JbDocument, name: String, rect: RectPx, kind: BoardKind,
        grid: SpriteGrid?, ids: () -> String): RegionChange {
        valid(doc); checkName(name); checkRect(rect)
        if (grid != null) checkGrid(rect, grid)
        val added = Board(freshId(doc, ids), name.trim(), kind, rect, grid = grid)
        return RegionChange(checked(doc.copy(version = maxOf(doc.version, DOC_VERSION), boards = doc.boards + added, activeBoardId = added.id)))
    }

    private fun geometryAllowed(board: Board) {
        if (board.locked) throw DocException("Unlock this board before moving or resizing it")
        if (board.kind == BoardKind.ANIMATION) {
            if (board.frames.size > 1) throw DocException("Animation with multiple frames is fixed; use Move all frames")
            throw DocException("Animation geometry needs a region pixel transaction")
        }
    }

    private fun checkGrid(rect: RectPx, grid: SpriteGrid) {
        if (grid.cols < 1 || grid.rows < 1 || grid.cellW < 1 || grid.cellH < 1 ||
            grid.cols.toLong() * grid.cellW != rect.w.toLong() || grid.rows.toLong() * grid.cellH != rect.h.toLong()) {
            throw DocException("Sprite board size must be a whole grid of cells")
        }
    }

    internal fun checkRect(rect: RectPx) {
        if (rect.w <= 0 || rect.h <= 0 || rect.x.toLong() + rect.w > Int.MAX_VALUE ||
            rect.y.toLong() + rect.h > Int.MAX_VALUE) throw DocException("Board bounds must contain addressable pixels")
    }

    private fun checkName(name: String) {
        if (name.isBlank()) throw DocException("Give this board a name")
    }

    internal fun freshId(doc: JbDocument, ids: () -> String): String {
        val used = buildSet {
            add(doc.id)
            doc.boards.forEach { add(it.id); addAll(it.frames.map(Frame::id)) }
            doc.layers.forEach { add(it.id); addAll(DocOps.storedCels(it).map(Cel::id)) }
        }
        return ids().also { if (it.isBlank() || it in used) throw DocException("ID generator returned an empty or existing ID") }
    }

    private fun update(doc: JbDocument, id: String, edit: (Board) -> Board): JbDocument {
        valid(doc)
        val changed = edit(board(doc, id))
        return checked(doc.copy(boards = doc.boards.map { if (it.id == id) changed else it }))
    }

    internal fun board(doc: JbDocument, id: String): Board =
        doc.boards.firstOrNull { it.id == id } ?: throw DocException("No such board")

    internal fun valid(doc: JbDocument) {
        val errors = DocOps.validate(doc)
        if (errors.isNotEmpty()) throw DocException(errors.joinToString("; "))
    }

    internal fun checked(doc: JbDocument): JbDocument = doc.also { valid(it) }
}
