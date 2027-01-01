package cc.joycreator.joybrush.core.doc

import kotlin.concurrent.Volatile

/**
 * Creating and checking documents: the little bit of logic that `document.json` cannot hold.
 *
 * [validate] exists because a document arrives from outside — a shared `.joybrush`, a hand-edited
 * json, a future Joy Brush — and a renderer that trusts a broken document crashes on the phone instead
 * of telling the person what is wrong. So every rule states what is wrong in words, in the person's
 * terms, and returns ALL the problems rather than the first one: a person fixing a document should
 * see the whole list once.
 */
object DocOps {

    /** Paper colour is stored as `#RRGGBB` — the format every layer panel already speaks. */
    private val PAPER_COLOR = Regex("^#[0-9a-fA-F]{6}$")

    /**
     * A new document: one CANVAS board at (0,0,w,h) named "Board 1", one PAINT layer "Layer 1".
     *
     * A document with no room cannot be drawn on, so that is refused here rather than left for
     * [validate] — a caller making a document is a program, and should hear about it at once.
     * Lead ruling, 2026-09-28.
     */
    fun newDocument(id: String, name: String, w: Int, h: Int, ids: () -> String): JbDocument {
        require(w > 0 && h > 0) { "a new document needs some room: ${w}x$h" }
        val boardId = ids()
        val layerId = ids()
        val celId = ids()
        return JbDocument(
            id = id,
            name = name,
            boards = listOf(
                Board(
                    id = boardId,
                    name = "Board 1",
                    kind = BoardKind.CANVAS,
                    rect = RectPx(0, 0, w, h),
                ),
            ),
            layers = listOf(
                Layer(
                    id = layerId,
                    name = "Layer 1",
                    kind = LayerKind.PAINT,
                    cels = listOf(Cel(id = celId)),
                ),
            ),
            activeLayerId = layerId,
            activeBoardId = boardId,
        )
    }

    /**
     * GOTO-d: a drawing that keeps words is a version 17 file (an older build says it is from a newer Joy Brush). Where the
     * words stand came with version 18. Never lower than [version], but for a 19 that is no longer needed.
     */
    fun versionForWords(version: Int, layers: List<Layer>): Int = when {
        // JB-maskselect: only a drawing with such a mask is a version 19 file; without one any more, older apps open it again.
        layers.any { it.maskHides } -> maxOf(version, MASK_HIDES_DOC_VERSION)
        version == MASK_HIDES_DOC_VERSION -> versionForWords(DOC_VERSION, layers)
        layers.any { it.text?.let { t -> t.place != null || t.wrapEm != null } == true } -> maxOf(version, TEXT_PLACE_DOC_VERSION)
        layers.any { it.text != null } -> maxOf(version, TEXT_LAYER_DOC_VERSION)
        else -> version
    }

    /**
     * The last document found sound. One step along a frame strip checked the same document five times and every played
     * frame once more: 7 ms a step for 300 frames on ten layers on a fast computer. Documents never change once made, and
     * two that share their parts compare at once.
     */
    @Volatile private var lastSound: JbDocument? = null

    /** Every problem found (empty = valid). One message per problem, never a crash. */
    fun validate(doc: JbDocument): List<String> {
        if (doc == lastSound) { lastSound = doc; return emptyList() } // the newer copy: what is made from it shares its parts
        return problems(doc).also { if (it.isEmpty()) lastSound = doc }
    }

    private fun problems(doc: JbDocument): List<String> {
        val out = ArrayList<String>()

        // 1 — is this even a Joy Brush document, and can this build understand it?
        if (doc.format != DOC_FORMAT) out += "not a Joy Brush document: format is \"${doc.format}\""
        if (doc.version > NEWEST_DOC_VERSION) {
            out += "document is from a newer Joy Brush (version ${doc.version}, this build reads $NEWEST_DOC_VERSION)"
        }

        // 2 — ids address things, so they have to be unique.
        out += duplicateIds(doc.boards.map { it.id }) { "two boards are both called \"$it\"" }
        out += duplicateIds(doc.layers.map { it.id }) { "two layers are both called \"$it\"" }
        for (l in doc.layers) {
            out += duplicateIds(l.cels.map { it.id }) { "layer \"${l.id}\" has two cels called \"$it\"" }
        }

        // 3 — a board with no room exports nothing.
        for (b in doc.boards) {
            if (b.rect.w <= 0 || b.rect.h <= 0) {
                out += "board \"${b.id}\" has no room: it is ${b.rect.w} by ${b.rect.h}"
            }
        }

        // 4 — an animation board that cannot play.
        for (b in doc.boards) if (b.kind == BoardKind.ANIMATION) {
            if (b.frames.isEmpty()) out += "animation board \"${b.id}\" has no frames"
            out += duplicateIds(b.frames.map { it.id }) { "board \"${b.id}\" has two frames called \"$it\"" }
            for (f in b.frames) {
                if (f.holdFrames < 1) {
                    out += "board \"${b.id}\" frame \"${f.id}\" is held for ${f.holdFrames} frames"
                }
                if (f.tween && f.holdFrames <= 1) {
                    out += "board \"${b.id}\" frame \"${f.id}\" has tweening on, but tweening needs a hold longer than 1 frame"
                }
                if (f.tween && doc.version < FRAME_TWEEN_DOC_VERSION) {
                    out += "board \"${b.id}\" frame \"${f.id}\" uses tweening, which needs document version $FRAME_TWEEN_DOC_VERSION"
                }
            }
            // `!in` rather than `<` / `>`, so NaN is caught instead of sailing through both tests.
            if (b.fps !in 1f..60f) out += "board \"${b.id}\" runs at ${b.fps} fps (must be 1 to 60)"
        }

        // 4b — a document board always says what page it shows, and no other board carries one (DOC-1h).
        for (b in doc.boards) {
            if (b.kind == BoardKind.DOCUMENT && b.doc == null) out += "document board \"${b.id}\" has no page"
            if (b.kind != BoardKind.DOCUMENT && b.doc != null) out += "board \"${b.id}\" is a ${b.kind} board and cannot carry a page"
            val s = b.doc?.scroll
            if (s != null && !(s >= 0f && s.isFinite())) out += "document board \"${b.id}\" is scrolled to $s"
            if (b.kind == BoardKind.DOCUMENT && doc.version < DOCUMENT_BOARD_DOC_VERSION)
                out += "document boards need document version $DOCUMENT_BOARD_DOC_VERSION"
        }
        // 4c (DOC-1i, owner E1): play-while-held is an animation board's setting, saved from version 16.
        for (b in doc.boards) if (b.holdToPlay) {
            if (b.kind != BoardKind.ANIMATION) out += "board \"${b.id}\" is a ${b.kind} board: only an animation board plays while held"
            if (doc.version < HOLD_PLAY_DOC_VERSION) out += "board \"${b.id}\" plays while held, which needs document version $HOLD_PLAY_DOC_VERSION"
        }

        // 4d (GOTO-d): a text layer's words, saved from version 17.
        for (l in doc.layers) l.text?.let { t ->
            if (doc.version < TEXT_LAYER_DOC_VERSION) out += "layer \"${l.id}\" keeps its words, which needs document version $TEXT_LAYER_DOC_VERSION"
            else if (doc.version < TEXT_PLACE_DOC_VERSION && (t.place != null || t.wrapEm != null))
                out += "layer \"${l.id}\" keeps where its words stand, which needs document version $TEXT_PLACE_DOC_VERSION"
            if (l.kind != LayerKind.PAINT) out += "layer \"${l.id}\" is a ${l.kind} layer: only a paint layer keeps words"
            for (p in t.problems()) out += "layer \"${l.id}\"'s text: $p"
        }

        // 5 — a sprite board with no grid is a plain rectangle by accident.
        for (b in doc.boards) if (b.kind == BoardKind.SPRITE) {
            val g = b.grid
            when {
                g == null -> out += "sprite board \"${b.id}\" has no grid"
                g.cols < 1 || g.rows < 1 || g.cellW < 1 || g.cellH < 1 ->
                    out += "sprite board \"${b.id}\" has a grid with no cells (${g.cols}x${g.rows} of ${g.cellW}x${g.cellH})"
            }
        }

        if (doc.paper.screenTransparent && doc.version < 7) out += "screen transparency needs document version 7"
        val boardsById = doc.boards.associateBy { it.id }

        val regional = doc.layers.any { it.regions.isNotEmpty() }
        if (regional) {
            if (doc.version < 6) out += "region animation needs document version 6"
            val animated = doc.boards.filter { it.kind == BoardKind.ANIMATION }
            // ANIMATION_CLIPS C1: clips may overlap when no layer animates in both; one layer's frames never overlap.
            fun overlaps(a: Board, b: Board) = a.rect.x.toLong() < b.rect.x.toLong()+b.rect.w && b.rect.x.toLong() < a.rect.x.toLong()+a.rect.w &&
                a.rect.y.toLong() < b.rect.y.toLong()+b.rect.h && b.rect.y.toLong() < a.rect.y.toLong()+a.rect.h
            for (layer in doc.layers) {
                val mine = layer.regions.filterNot { it.held }.mapNotNull { r -> animated.firstOrNull { it.id == r.boardId } }
                for ((i, a) in mine.withIndex()) for (b in mine.take(i)) if (overlaps(a, b)) {
                    out += "layer \"${layer.name}\" animates in two overlapping boards, \"${b.name}\" and \"${a.name}\""
                }
            }
            for (board in animated) if (board.currentFrameId == null || board.frames.none { it.id == board.currentFrameId }) {
                out += "animation board \"${board.id}\" has no valid current frame"
            }
        }

        for(layer in doc.layers) {
            if(layer.cels.any { it.parts.isNotEmpty() } && doc.version<13) out += "Linked component drawings need document version 13"
            out += CelParts.errors(layer)
        }

        // 6 & 7 — a layer is either static (one cel) or animated in exactly one ANIMATION board.
        for (l in doc.layers) {
            if (l.regions.isNotEmpty()) {
                val celIds = l.cels.mapTo(HashSet()) { it.id }
                // Region ownership is shared by raster and vector layers. Each renderer/exporter
                // checks its own capabilities; document validation must not impose raster storage.
                if (l.animatedIn != null || l.frameCel.isNotEmpty()) out += "layer \"${l.id}\" mixes legacy and region animation"
                if (l.sharedCelId == null || l.sharedCelId !in celIds) out += "layer \"${l.id}\" has no shared canvas cel"
                out += duplicateIds(l.regions.map { it.boardId }) { "layer \"${l.id}\" has two regions for board \"$it\"" }
                val owner = HashMap<String,String>()
                for (region in l.regions) {
                    val board = boardsById[region.boardId]
                    if (board == null || board.kind != BoardKind.ANIMATION) {
                        out += "layer \"${l.id}\" has a region without an animation board"
                        continue
                    }
                    val frameIds = board.frames.mapTo(HashSet()) { it.id }
                    if (region.frameCel.keys != frameIds) out += "layer \"${l.id}\" region \"${board.id}\" does not map every frame exactly"
                    for (cel in try { CelParts.reachable(l,region.frameCel.values) } catch(e:DocException) { region.frameCel.values.toSet() }) {
                        if (cel !in celIds || cel == l.sharedCelId) out += "layer \"${l.id}\" region \"${board.id}\" has an invalid frame cel \"$cel\""
                        val previous = owner.put(cel,board.id)
                        if (previous != null && previous != board.id) out += "layer \"${l.id}\" shares a frame cel between boards"
                    }
                }
                continue
            }
            if (l.sharedCelId != null && (l.cels.size != 1 || l.cels.single().id != l.sharedCelId)) {
                out += "layer \"${l.id}\" has an invalid shared canvas cel"
            }
            val anim = l.animatedIn
            if (anim == null) {
                if (l.cels.size != 1) {
                    out += "layer \"${l.id}\" is not animated so it has ${l.cels.size} cels (it needs 1)"
                }
                if (l.frameCel.isNotEmpty()) {
                    out += "layer \"${l.id}\" is not animated but has ${l.frameCel.size} frame mappings"
                }
            } else {
                val board = boardsById[anim]
                when {
                    board == null -> out += "layer \"${l.id}\" animates on board \"$anim\", which is not in this document"
                    board.kind != BoardKind.ANIMATION ->
                        out += "layer \"${l.id}\" animates on board \"$anim\", which is a ${board.kind} board"
                    else -> {
                        val celIds = l.cels.mapTo(HashSet()) { it.id }
                        val frameIds = board.frames.mapTo(HashSet()) { it.id }
                        for (f in board.frames) {
                            val cel = l.frameCel[f.id]
                            when {
                                cel == null -> out += "layer \"${l.id}\" has no cel for frame \"${f.id}\""
                                cel !in celIds -> out += "layer \"${l.id}\" shows frame \"${f.id}\" with cel \"$cel\", which it does not have"
                            }
                        }
                        // And the other way round: a mapping for a frame that does not exist is junk
                        // that would otherwise sit in the file forever. Lead ruling, 2026-09-28.
                        for (id in l.frameCel.keys) {
                            if (id !in frameIds) {
                                out += "layer \"${l.id}\" maps frame \"$id\", which is not a frame of board \"$anim\""
                            }
                        }
                    }
                }
            }
        }

        // 7b — masks and clipping (JB-2.23, R48).
        for ((index, l) in doc.layers.withIndex()) {
            val m = l.mask
            if (m != null) {
                // A mask multiplies the look tiles (R48), payload or not.
                if (!l.kind.hasPixels) out += "layer \"${l.id}\" is ${l.kind}, and only a layer of pixels can have a mask"
                if (l.cels.any { it.id == m.id }) out += "layer \"${l.id}\" has a mask and a cel both called \"${m.id}\""
                if (m.strokesFile != null) out += "the mask of layer \"${l.id}\" has strokes; a mask is pixels"
                if (m.floatTiles.isNotEmpty()) out += "the mask of layer \"${l.id}\" has media state; a mask is pixels"
            }
            if (l.maskHides) {
                if (m == null) out += "layer \"${l.id}\" says its mask hides, and it has no mask"
                if (doc.version < MASK_HIDES_DOC_VERSION) out += "layer \"${l.id}\" has a mask that hides, which needs document version $MASK_HIDES_DOC_VERSION"
            }
            if (l.clip && index == 0) out += "layer \"${l.id}\" is clipped, and there is no layer below it to clip to"
        }

        // 8 — before version 10 pixels and strokes were different truths and a cel was one or the other (INK or PAINT).
        // Since version 10 (R51 Phase 3) a pixel cel may hold lines too, and there is no INK layer at all.
        for (l in doc.layers) for (c in l.cels) when (l.kind) {
            LayerKind.PAINT, LayerKind.MEDIA ->
                if (c.strokesFile != null && doc.version < 10) out += "layer \"${l.id}\" is paint, so cel \"${c.id}\" cannot have strokes before document version 10"
            LayerKind.INK -> {
                if (doc.version >= 10) out += "layer \"${l.id}\" is INK, a kind version 10 reads as paint"
                else if (c.tiles.isNotEmpty()) out += "layer \"${l.id}\" is ink, so cel \"${c.id}\" cannot have tiles"
            }
        }
        // 8c — slabs, looks and frozen brushes (JB-5.20 D2, D3, D5, D14). What needs the line RECORDS to check (a brush id
        // that resolves, record and slab seqs that do not collide, a look on a tile lines cross) is LineRules'.
        out += slabAndLookProblems(doc)
        // 8b — realistic media is a payload on the tiles of a pixel cel (R51), one entry per tile. MEDIA is a v8 kind only.
        for (l in doc.layers) {
            if (l.kind == LayerKind.MEDIA && doc.version >= 9) {
                out += "layer \"${l.id}\" is MEDIA, a kind version 9 reads as paint"
            }
            for (c in l.cels) {
                if (c.floatTiles.isNotEmpty() && !l.kind.hasPixels) {
                    out += "layer \"${l.id}\" is ${l.kind.name.lowercase()}, so cel \"${c.id}\" cannot have media state"
                }
                if (c.floatTiles.isNotEmpty() && l.kind == LayerKind.PAINT && doc.version < 9) {
                    out += "pencil, watercolour and oil on a paint layer need document version 9"
                }
                if (c.floatTiles.size != c.floatTiles.toSet().size) out += "cel \"${c.id}\" of layer \"${l.id}\" lists a media tile twice"
            }
        }

        // 9 — a saved document remembers where the person was.
        doc.activeLayerId?.let { id ->
            if (doc.layers.none { it.id == id }) out += "the active layer \"$id\" is not in this document"
        }
        doc.activeBoardId?.let { id ->
            if (doc.boards.none { it.id == id }) out += "the active board \"$id\" is not in this document"
        }

        // 10 — values a renderer would multiply by, or paint with.
        for (l in doc.layers) {
            if (l.opacity !in 0f..1f) out += "layer \"${l.id}\" is ${l.opacity} opaque (must be 0 to 1)"
        }
        if (!PAPER_COLOR.matches(doc.paper.color)) {
            out += "the paper colour \"${doc.paper.color}\" is not a #RRGGBB colour"
        }
        // Zero hides the paper and a huge scale shows one texel stretched across the page. Lead
        // ruling, 2026-09-28. `isNaN` first, because NaN answers false to every comparison below.
        //
        // The scale keeps its v3 rule on purpose (JB-9.05, specialist answer 3): the 0.25..4 window
        // is a CLAMP inside `PaperState.resolve`, not a validation rule, so a file written by a build
        // that allowed 64 still opens and still gets a sane paper instead of turning red on open.
        val scale = doc.paper.textureScale
        if (scale.isNaN() || scale <= 0f || scale > 64f) {
            out += "the paper texture is scaled ${scale}x (must be over 0 and no more than 64)"
        }
        // 10b — the v4 paper controls (JB-9.05). `show` and `bite` are fractions a renderer multiplies
        // by, so a value outside 0..1 is either an invisible paper or brushes that feel too much or
        // nothing; `!in` rather than `< 0f || > 1f` so NaN is refused too, since a NaN `show` is a
        // paper pass that draws nothing at all and says so nowhere.
        //
        // **`lookId` and `textureId` are NOT checked here.** `DocOps` knows nothing about the paper
        // catalogue, and an id it cannot resolve is not a broken document: a drawing saved with a paper
        // a later Joy Brush added must still open here. `PaperState.problems` resolves the ids and says
        // so, which is the one place that can do it without this file growing a dependency on the
        // catalogue.
        if (doc.paper.show !in 0f..1f) {
            out += "the paper is shown at ${doc.paper.show} (must be 0 to 1)"
        }
        if (doc.paper.bite !in 0f..1f) {
            out += "the paper's bite is ${doc.paper.bite} (must be 0 to 1)"
        }
        // A tint is a colour a renderer parses, so the same `^#[0-9A-Fa-f]{6}$` the paper's own colour
        // is held to. Null is not a bad tint: null means "the look's own colours".
        val tint = doc.paper.tint
        if (tint != null && !PAPER_COLOR.matches(tint)) {
            out += "the paper tint \"$tint\" is not a #RRGGBB colour"
        }

        // 11 — a document with nothing in it is not a document. Lead ruling, 2026-09-28.
        if (doc.boards.isEmpty()) out += "this document has no boards"
        if (doc.layers.isEmpty()) out += "this document has no layers"

        return out
    }

    /**
     * JB-5.20a rule 8c: the parts of the lines-in-one-layer format that `document.json` can check on its own.
     * One message per problem. See [Cel] for the shape these rules protect.
     */
    private fun slabAndLookProblems(doc: JbDocument): List<String> {
        val out = ArrayList<String>()
        if (doc.brushes.isNotEmpty() && doc.version < 10) out += "frozen brush copies need document version 10"
        out += duplicateIds(doc.brushes) { "the drawing keeps two frozen copies of brush \"$it\"" }
        for (id in doc.brushes) if (id.isBlank()) out += "the drawing keeps a frozen brush copy with no id"

        for (l in doc.layers) for (c in l.cels + listOfNotNull(l.mask)) {
            val where = "cel \"${c.id}\" of layer \"${l.id}\""
            val isMask = l.mask === c
            if ((c.slabs.isNotEmpty() || c.looks.isNotEmpty()) && doc.version < 10) {
                out += "$where has pixel slabs or saved looks, which need document version 10"
            }
            if (isMask && (c.slabs.isNotEmpty() || c.looks.isNotEmpty())) {
                out += "the mask of layer \"${l.id}\" has pixel slabs or looks; a mask is one plain tile per place"
                continue
            }
            if ((c.slabs.isNotEmpty() || c.looks.isNotEmpty()) && !l.kind.hasPixels) {
                out += "layer \"${l.id}\" is ${l.kind.name.lowercase()}, so $where cannot have slabs or looks"
            }
            val tiles = c.tiles.toHashSet()
            val seen = HashSet<Pair<String, Long>>()
            for (s in c.slabs) {
                when {
                    !isTileKey(s.key) -> out += "a slab of $where is on \"${s.key}\", which is not a \"tx_ty\" tile key"
                    s.key !in tiles -> out += "a slab of $where is on tile \"${s.key}\", which the cel does not list as having pixels"
                }
                if (s.seq < 0) out += "a slab of $where on tile \"${s.key}\" has seq ${s.seq} (a seq is 0 or more)"
                if (!SlabOps.known(s.op)) out += "a slab of $where on tile \"${s.key}\" is applied with \"${s.op}\", which nothing composites"
                if (!seen.add(s.key to s.seq)) out += "tile \"${s.key}\" of $where has two slabs at seq ${s.seq}"
            }
            out += duplicateIds(c.looks) { "$where keeps a look for tile \"$it\" twice" }
            for (k in c.looks) if (!isTileKey(k)) out += "$where keeps a look for \"$k\", which is not a \"tx_ty\" tile key"
            if (c.looks.isNotEmpty() && c.strokesFile == null) {
                out += "$where keeps looks, and has no lines; a look is only saved for a tile that lines cross"
            }
        }
        return out
    }

    /** `"3_-2"` is a tile key, `"3"` and `"3_4_5"` are not. Signed, because the canvas is unbounded. */
    internal fun isTileKey(key: String): Boolean {
        val xy = key.split('_', limit = 2)
        return xy.size == 2 && xy[0].toIntOrNull() != null && xy[1].toIntOrNull() != null
    }

    /** Every cel of a layer that holds tiles in the archive: its [Layer.cels] and its mask (JB-2.23, R48). */
    fun storedCels(layer: Layer): List<Cel> = layer.mask?.let { layer.cels + it } ?: layer.cels

    /** The cel a layer shows on a frame: static → its only cel; animated → what the frame maps to. */
    fun celFor(layer: Layer, frameId: String?): Cel? {
        if (layer.regions.isNotEmpty()) throw DocException("region pixels require a board-aware paint plan")
        if (layer.animatedIn == null) return layer.cels.singleOrNull()
        val celId = frameId?.let { layer.frameCel[it] } ?: return null
        return layer.cels.firstOrNull { it.id == celId }
    }

    /** Tile key helpers: `key(3, -2)` is `"3_-2"`, and `tileOf` floors to [TILE_SIZE] either way. */
    fun key(tx: Int, ty: Int): String = "${tx}_$ty"

    /** Which tile a pixel is in. The canvas is unbounded, so this floors and stays negative. */
    fun tileOf(px: Int, py: Int): Pair<Int, Int> = px.floorDiv(TILE_SIZE) to py.floorDiv(TILE_SIZE)

    /** One message per id that appears more than once, in the order it first repeats. */
    private fun duplicateIds(ids: List<String>, message: (String) -> String): List<String> {
        val seen = HashSet<String>()
        val repeated = LinkedHashSet<String>()
        for (id in ids) if (!seen.add(id)) repeated.add(id)
        return repeated.map(message)
    }
}
