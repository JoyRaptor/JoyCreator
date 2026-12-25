package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.fill.MaskPaintMode
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.PaintFloat
import cc.joycreator.joybrush.core.select.Resample
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.text.TextRecipe

/**
 * What a [PaintLift] needs of the canvas. Every call except [onGl] and [post] runs ON the GL thread (inside [onGl]).
 * `JbCanvasView` is the real one; a test can stand in for it.
 */
interface PaintLiftGl {
    fun onGl(block: () -> Unit)
    fun post(block: () -> Unit)
    /** The layer's PAINT on [key]: where editable lines cross it, its paint items composed without the lines (SEL-b). */
    fun readTile(layerId: String, key: Long): ByteArray?
    /** Why [keys] of [layerId] can't be moved, in words; null = they can. */
    fun refusal(layerId: String, keys: Collection<Long>): String?
    fun beginLift(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>, items: PaintMoveItems? = null)
    fun setLiftTransform(rowMajor: DoubleArray?)
    /** EVD-g: draw each floating tile through these mesh points (document px, [Resample.meshPoints]); null = the transform. */
    fun setLiftMesh(mesh: Map<Long, FloatArray>?) {}
    /** EVD-c: draw the floating paint with this colour shift (hue degrees, saturation, brightness); null = as it is. */
    fun setLiftColour(hsb: FloatArray?) {}
    fun endLift()
    /** DAY-8: as [beginLift], beside the lifts already shown (paint of several layers in one hand). */
    fun beginLiftToo(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>, items: PaintMoveItems? = null) =
        beginLift(layerId, shownInstead, floating, items)
    /** DAY-8: the newest [count] undo steps become one. */
    fun mergeNewest(count: Int) {}
    /** ONE undo step; throws with words when refused. [items] makes the move on tiles editable lines cross (SEL-b). */
    fun writeMove(layerId: String, changes: Map<Long, ByteArray?>, items: PaintMoveItems? = null): Int
    /** The fill pen's write for [mask] filled with [argb] (ONE undo step); false = nothing changed. */
    fun writeFill(layerId: String, mask: SelectionMask, argb: Int, mode: MaskPaintMode): Boolean
    /** GOTO-a: [writeFill] with a gradient ([shade], a colour per pixel). Fakes without gradients fill flat. */
    fun writeShadedFill(layerId: String, mask: SelectionMask, argb: Int, mode: MaskPaintMode,
                        shade: cc.joycreator.joybrush.core.fill.PixelColour): Boolean = writeFill(layerId, mask, argb, mode)
    /** A text layer's words, null on any other layer (or where words can't follow their paint). */
    fun words(layerId: String): TextRecipe? = null
    /** Every tile [layerId] has paint on. */
    fun tileKeys(layerId: String): Collection<Long> = emptyList()
    /** The words as they stand after the paint write just made, in that same undo step. */
    fun keepWords(layerId: String, words: TextRecipe) {}
    /** The newest undo step, by identity: anything else that changes the drawing changes it. */
    fun historyTop(): Any?
    fun historyChanged()
    /**
     * EVD-o: there is room for about [bytes] more in memory now. A whole photo is 80 to 140 tiles of 256 KB, picked up
     * with its copies; when there isn't room the lift says so in words instead of the app running out of memory.
     */
    fun roomFor(bytes: Long): Boolean = true
}

/**
 * SEL-b: what a paint write means on tiles that editable lines cross, where the tile is composed from paint items and lines
 * and the bytes of [PaintLiftGl.writeMove] can't be written as they are. [from] is the float the layer holds now (its
 * earlier placement is taken away, its source cleared if that was not done yet), [to] the float it holds after (null: none),
 * [sourceCover] where [from] was lifted off the layer, [placed] the paint alone where it lands now.
 */
class PaintMoveItems(val from: Any?, val to: Any?, val sourceCover: Map<Long, ByteArray>, val placed: Map<Long, ByteArray>)

/**
 * A copy of paint, held by Joy Brush's own clipboard: premultiplied tiles and their coverage, in document space. [words]:
 * the whole of a text layer was copied, so pasted it can be a text layer again (edge hunt 12-23).
 */
class PaintClip(
    val tiles: Map<Long, ByteArray>, val cover: SelectionMask, val words: TextRecipe? = null,
    /**
     * DAY-6: the picture is kept larger than it lies on the page, and lies there through this. While it is in the hand every
     * size is made from the large one, so enlarging it stays sharp. Null = [tiles] are the page's own pixels.
     */
    val laid: Homography? = null,
) {
    /**
     * The box of the paint itself. The lasso's own box ([cover]) can be far larger, and a paste placed by it could leave a
     * small mark out of sight. Worked out once, on the thread that asks first (the copy does, off the main thread).
     */
    val ink: cc.joycreator.joybrush.core.doc.RectPx? by lazy {
        val s = cc.joycreator.joybrush.core.paint.Tiles.SIZE
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
        for ((key, t) in tiles) {
            val ox = cc.joycreator.joybrush.core.paint.Tiles.tx(key) * s; val oy = cc.joycreator.joybrush.core.paint.Tiles.ty(key) * s
            for (y in 0 until s) for (x in 0 until s) if (t[(y * s + x) * 4 + 3].toInt() != 0) {
                if (ox + x < x0) x0 = ox + x; if (ox + x > x1) x1 = ox + x; if (oy + y < y0) y0 = oy + y; if (oy + y > y1) y1 = oy + y
            }
        }
        if (x1 < x0) null else cc.joycreator.joybrush.core.doc.RectPx(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    /** This paint moved by [h] (a plain move lands on whole pixels), its words with it; null = that can't be done. */
    fun moved(h: Homography): PaintClip? {
        val at = h.wholePixels()
        val l = PaintFloat.pasted(tiles, cover, at) as? PaintFloat.Lifted.Ok ?: return null
        return PaintClip(l.float.floatingTiles, l.float.coverNow(), words?.moved(at))
    }
}

/**
 * G9 (owner report 12-04): a paint selection, lifted off one layer, that the Select box moves, flips, scales, rotates,
 * duplicates, deletes and fills, each as ONE undo step ([cc.joycreator.joybrush.core.select.PaintFloat] does the
 * pixels). Made on the UI thread, which it answers at once; the work runs on the GL thread in order. Paint on tiles that
 * editable lines cross moves too (SEL-b): the lines stay put and the paint goes ([PaintMoveItems]). When the GL side
 * refuses (nothing to lift, the drawing changed underneath), [refused] hears why in words on
 * the UI thread and the lift is dead: every later call is a no.
 */
class PaintLift private constructor(
    private val gl: PaintLiftGl,
    firstLayer: String,
    private val refused: (String) -> Unit,
) : HeldPaint {
    /** The layer the paint is lifted from: set once on the GL thread before any work (EVD-m may pick another layer). */
    @Volatile override var layerId: String = firstLayer
        private set
    @Volatile private var dead = false
    // UI thread
    private var placed: Homography = Homography.IDENTITY
    private var gesture: Homography = Homography.IDENTITY
    // GL thread
    /** DAY-6: where the paint lay already when it came into the hand: the box's moves come after this. */
    private var before: Homography = Homography.IDENTITY
    private var float: PaintFloat? = null
    private var mark: Any? = null
    private var showing = false

    private fun fail(reason: String) {
        float = null
        if (showing) { gl.endLift(); showing = false }
        gl.post { if (!dead) { dead = true; refused(reason) } }
    }

    private fun show(f: PaintFloat) {
        gl.beginLift(layerId, f.shownInstead(), f.floatingTiles, PaintMoveItems(f, f, f.sourceCover, emptyMap()))
        gl.setLiftTransform(f.placed.m)
        showing = true
    }

    /** The words this float is the paint of: a text layer that holds nothing else. Null = no words, or only a part of them. */
    private fun wordsOf(f: PaintFloat): TextRecipe? {
        val words = gl.words(layerId) ?: return null
        if (!f.aloneOnItsTiles()) return null
        val elsewhere = gl.tileKeys(layerId).any { k -> k !in f.written && gl.readTile(layerId, k)?.any { it.toInt() != 0 } == true }
        return words.takeUnless { elsewhere }
    }

    /**
     * After a write: a text layer's words are kept as they stand now, in the same undo step, so new words or another font
     * later come back where, as big, turned and coloured as these are.
     */
    private fun followWords(f: PaintFloat, change: (TextRecipe) -> TextRecipe) {
        val words = wordsOf(f) ?: return
        val next = change(words)
        if (next != words) gl.keepWords(layerId, next)
    }

    private fun stale(): Boolean {
        if (gl.historyTop() === mark) return false
        fail("The drawing changed. Select the paint again.")
        return true
    }

    private fun startGl(make: () -> PaintFloat.Lifted, writeAtOnce: Boolean, at: Homography = Homography.IDENTITY) {
        val lifted = try { make() }
            catch (e: OutOfMemoryError) { PaintFloat.Lifted.Refused(PaintFloat.MEMORY) }
            catch (e: Exception) { PaintFloat.Lifted.Refused(e.message ?: "That paint can't be picked up.") }
        val f = when (lifted) {
            is PaintFloat.Lifted.Refused -> { fail(lifted.reason); return }
            is PaintFloat.Lifted.Ok -> lifted.float
        }
        val keys = if (at === Homography.IDENTITY) f.floatingTiles.keys + f.written else PaintFloat.reach(f.floatingTiles.keys, at).orEmpty()
        gl.refusal(layerId, keys)?.let { fail(it); return }
        try {
            if (writeAtOnce) {
                when (val p = f.plan(at) { gl.readTile(layerId, it) }) {
                    is PaintFloat.Plan.Refused -> { fail(p.reason); return }
                    is PaintFloat.Plan.Changes -> {
                        gl.writeMove(layerId, p.changes, PaintMoveItems(f, f, f.sourceCover, p.placedPaint)); f.accept(p); gl.historyChanged()
                    }
                }
            }
            float = f
            mark = gl.historyTop()
            show(f)
        } catch (e: OutOfMemoryError) {
            fail(PaintFloat.MEMORY)
        } catch (e: Exception) {
            fail(e.message ?: "That paint can't be moved.")
        }
    }

    override fun setTransform(h: Homography) {
        if (dead) return
        gesture = h
        val total = placed.then(h)
        gl.onGl { if (float != null && showing) gl.setLiftTransform(before.then(total).m) }
    }

    override fun commit(): Boolean {
        if (dead) return false
        val total = placed.then(gesture)
        placed = total
        gesture = Homography.IDENTITY
        gl.onGl {
            val f = float ?: return@onGl
            if (stale()) return@onGl
            if (showing) { gl.endLift(); showing = false }
            try {
                if (!room(gl, f.floatingTiles.size * PLAN_BYTES_PER_TILE)) { fail(PaintFloat.MEMORY); return@onGl }
                when (val p = f.plan(before.then(total)) { gl.readTile(layerId, it) }) {
                    is PaintFloat.Plan.Refused -> { fail(p.reason); return@onGl }
                    is PaintFloat.Plan.Changes -> {
                        val from = f.placed
                        val wrote = gl.writeMove(layerId, p.changes, PaintMoveItems(f, f, f.sourceCover, p.placedPaint)) > 0
                        f.accept(p)
                        if (wrote) {
                            from.inverse()?.then(f.placed)?.let { moved -> followWords(f) { it.moved(moved) } }
                            gl.historyChanged()
                        }
                    }
                }
                mark = gl.historyTop()
                show(f)
            } catch (e: OutOfMemoryError) {
                fail(PaintFloat.MEMORY)
            } catch (e: Exception) {
                fail(e.message ?: "That paint can't be moved.")
            }
        }
        return true
    }

    override fun previewBend(map: ((Double, Double) -> Pt?)?) {
        if (dead) return
        gl.onGl {
            val f = float ?: return@onGl
            if (!showing) return@onGl
            if (map == null) { gl.setLiftMesh(null); return@onGl }
            val from = f.placed
            val total: (Double, Double) -> Pt? = { x, y -> from.apply(Pt(x, y)).let { map(it.x, it.y) } }
            val mesh = Resample.meshPoints(f.floatingTiles.keys, total) ?: return@onGl
            gl.setLiftMesh(mesh.mapValues { (_, d) -> FloatArray(d.size) { d[it].toFloat() } })
        }
    }

    /** EVD-c: Adjust colour's live preview on this paint (no history); null = as it is. */
    fun previewColour(hueDeg: Float, saturation: Float, brightness: Float, on: Boolean) =
        previewAdjust(cc.joycreator.joybrush.core.select.ColourAdjust(hueDeg, saturation, brightness), on)

    /** GOTO-b: the whole Adjust colour previewed live (the GPU's JB_HSB + JB_TONE), no history. */
    override fun previewAdjust(adj: cc.joycreator.joybrush.core.select.ColourAdjust, on: Boolean) {
        if (dead) return
        val v = if (on) adj.vector() else null
        gl.onGl { if (float != null && showing) gl.setLiftColour(v) }
    }

    /** EVD-c: this paint recoloured where it is, ONE undo step; it then floats in its new colour. */
    fun recolour(hueDeg: Float, saturation: Float, brightness: Float): Boolean =
        adjust(cc.joycreator.joybrush.core.select.ColourAdjust(hueDeg, saturation, brightness))

    /** GOTO-b: this paint adjusted where it is (all of Adjust colour), ONE undo step; it then floats as adjusted. */
    override fun adjust(adj: cc.joycreator.joybrush.core.select.ColourAdjust): Boolean {
        if (dead) return false
        gl.onGl {
            val f = float ?: return@onGl
            if (stale()) return@onGl
            if (showing) { gl.endLift(); showing = false }
            try {
                if (!room(gl, f.floatingTiles.size * PLAN_BYTES_PER_TILE)) { fail(PaintFloat.MEMORY); return@onGl }
                when (val p = f.planAdjust(adj) { gl.readTile(layerId, it) }) {
                    is PaintFloat.Plan.Refused -> { fail(p.reason); return@onGl }
                    is PaintFloat.Plan.Changes -> {
                        val wrote = gl.writeMove(layerId, p.changes, PaintMoveItems(f, f, f.sourceCover, p.placedPaint)) > 0
                        f.accept(p)
                        if (wrote) { followWords(f) { it.recoloured(adj) }; gl.historyChanged() }
                    }
                }
                mark = gl.historyTop()
                show(f)
            } catch (e: OutOfMemoryError) {
                fail(PaintFloat.MEMORY)
            } catch (e: Exception) {
                fail(e.message ?: "That paint's colour can't be changed.")
            }
        }
        return true
    }

    override fun bend(map: (Double, Double) -> Pt?): Boolean {
        if (dead) return false
        placed = Homography.IDENTITY   // the bent paint is the new float, placed where it is
        gesture = Homography.IDENTITY
        gl.onGl {
            val f = float ?: return@onGl
            if (stale()) return@onGl
            if (showing) { gl.endLift(); showing = false }
            try {
                if (!room(gl, f.floatingTiles.size * PLAN_BYTES_PER_TILE)) { fail(PaintFloat.MEMORY); return@onGl }
                when (val p = f.planBend(map) { gl.readTile(layerId, it) }) {
                    is PaintFloat.Plan.Refused -> { fail(p.reason); return@onGl }
                    is PaintFloat.Plan.Changes -> {
                        if (gl.writeMove(layerId, p.changes, PaintMoveItems(f, f, f.sourceCover, p.placedPaint)) > 0) gl.historyChanged()
                        f.accept(p)
                        before = Homography.IDENTITY
                    }
                }
                mark = gl.historyTop()
                show(f)
            } catch (e: OutOfMemoryError) {
                fail(PaintFloat.MEMORY)
            } catch (e: Exception) {
                fail(e.message ?: "That paint can't bend.")
            }
        }
        return true
    }

    override fun clear(): Boolean {
        if (dead) return false
        dead = true
        gl.onGl {
            val f = float ?: return@onGl
            if (gl.historyTop() !== mark) {   // nothing was deleted, and the person is told
                float = null
                if (showing) { gl.endLift(); showing = false }
                gl.post { refused("The drawing changed. Select the paint again.") }
                return@onGl
            }
            if (showing) { gl.endLift(); showing = false }
            try {
                val changes = f.clear { gl.readTile(layerId, it) }
                if (gl.writeMove(layerId, changes, PaintMoveItems(f, null, f.sourceCover, emptyMap())) > 0) gl.historyChanged()
                f.cleared()
            } catch (e: OutOfMemoryError) {
                gl.post { refused(PaintFloat.MEMORY) }   // [dead] already, so [fail] would say nothing
            } catch (e: Exception) {
                val why = e.message ?: "That paint can't be deleted."
                gl.post { refused(why) }
            }
            float = null
        }
        return true
    }

    override fun fill(argb: Int): Boolean = fillWith(argb, null)

    /** GOTO-a: the selection filled with a gradient, ONE step, as [fill]. */
    override fun fillShaded(argb: Int, shade: cc.joycreator.joybrush.core.fill.PixelColour): Boolean = fillWith(argb, shade)

    private fun fillWith(argb: Int, shade: cc.joycreator.joybrush.core.fill.PixelColour?): Boolean {
        if (dead) return false
        placed = Homography.IDENTITY   // the fresh lift after the fill is made where the selection is now
        gesture = Homography.IDENTITY
        gl.onGl {
            val f = float ?: return@onGl
            if (stale()) return@onGl
            if (showing) { gl.endLift(); showing = false }
            val cover = f.coverNow()
            try {
                val changed = if (shade == null) gl.writeFill(layerId, cover, argb, MaskPaintMode.FILL)
                    else gl.writeShadedFill(layerId, cover, argb, MaskPaintMode.FILL, shade)
                if (changed) gl.historyChanged()
                float = null
                before = Homography.IDENTITY
                startGl({ PaintFloat.lift(cover, keepSource = false) { gl.readTile(layerId, it) } }, writeAtOnce = false)
            } catch (e: OutOfMemoryError) {
                fail(PaintFloat.MEMORY)
            } catch (e: Exception) {
                fail(e.message ?: "That fill could not be painted.")
            }
        }
        return true
    }

    /**
     * W1-P037 (Text look…): [clip] takes this paint's place, the old paint gone and the new written as ONE step, then
     * floating in the box as a paste does. Returns the new lift (this one is done); a refusal is said through [refused].
     */
    override fun replaceWith(clip: PaintClip): PaintLift? {
        if (dead) return null
        dead = true
        val next = PaintLift(gl, layerId, refused)
        gl.onGl {
            val f = float
            float = null
            if (showing) { gl.endLift(); showing = false }
            // nothing is written unless the drawing is as this lift last left it; the old paint then shows again
            if (f == null) { next.fail("That paint can't be changed."); return@onGl }
            if (gl.historyTop() !== mark) { next.fail("The drawing changed. Select the paint again."); return@onGl }
            try {
                val dressed = when (val l = PaintFloat.pasted(clip.tiles, clip.cover)) {
                    is PaintFloat.Lifted.Refused -> { next.fail(l.reason); return@onGl }
                    is PaintFloat.Lifted.Ok -> l.float
                }
                gl.refusal(layerId, dressed.floatingTiles.keys + f.written)?.let { next.fail(it); return@onGl }
                // the old paint taken away first, then the new put down over what that leaves: ONE write
                val cleared = f.clear { gl.readTile(layerId, it) }
                val read: (Long) -> ByteArray? = { k -> if (k in cleared) cleared[k] else gl.readTile(layerId, k) }
                when (val p = dressed.plan(Homography.IDENTITY, read)) {
                    is PaintFloat.Plan.Refused -> { next.fail(p.reason); return@onGl }
                    is PaintFloat.Plan.Changes -> {
                        val all = LinkedHashMap<Long, ByteArray?>(cleared)
                        all.putAll(p.changes)
                        // a tile the new paint leaves exactly as it was needs no write
                        val changes = all.filter { (k, v) -> !sameTile(gl.readTile(layerId, k), v) }
                        if (gl.writeMove(layerId, changes, PaintMoveItems(f, dressed, f.sourceCover, p.placedPaint)) > 0) gl.historyChanged()
                        f.cleared()
                        dressed.accept(p)
                    }
                }
                next.float = dressed
                next.mark = gl.historyTop()
                next.show(dressed)
            } catch (e: OutOfMemoryError) {
                next.fail(PaintFloat.MEMORY)
            } catch (e: Exception) {
                next.fail(e.message ?: "That paint can't be changed.")
            }
        }
        return next
    }

    private fun sameTile(a: ByteArray?, b: ByteArray?): Boolean = when {
        a == null || b == null -> (a ?: b)?.all { it.toInt() == 0 } ?: true
        else -> a.contentEquals(b)
    }

    /** The paint as it is now, for the clipboard ([done] on the UI thread; null = nothing could be read). */
    override fun copy(done: (PaintClip?) -> Unit) {
        if (dead) { done(null); return }
        gl.onGl {
            val f = float
            val clip = try {
                if (f == null || !room(gl, f.floatingTiles.size * COPY_BYTES_PER_TILE)) null
                else PaintClip(f.paintNow(), f.coverNow(), wordsOf(f)).takeIf { it.ink != null }
            } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }   // a huge selection: said in words, never a crash
            gl.post { done(clip) }
        }
    }

    override fun release() {
        if (dead) return
        dead = true
        gl.onGl {
            float?.let { keep(gl, layerId, it) }
            float = null
            if (showing) { gl.endLift(); showing = false }
        }
    }

    companion object {
        /**
         * DAY-6: paint let go of after it was sized or turned, by layer, as it was before: picked up again with nothing
         * painted since, it is sized from that and not from its smaller copy. Held only while memory is plentiful, and
         * only until the drawing is closed. GL threads.
         */
        private val kept = java.util.WeakHashMap<PaintLiftGl, LinkedHashMap<String, java.lang.ref.SoftReference<PaintFloat>>>()
        private const val KEPT = 6

        private fun keep(gl: PaintLiftGl, layerId: String, f: PaintFloat) = synchronized(kept) {
            if (!f.sharperThanItLies()) return@synchronized
            val mine = kept.getOrPut(gl) { LinkedHashMap() }
            mine.remove(layerId); mine[layerId] = java.lang.ref.SoftReference(f)
            while (mine.size > KEPT) mine.remove(mine.keys.first())
        }

        /** [f] just lifted off [layerId], made from what was kept when it is still the same paint. */
        private fun known(gl: PaintLiftGl, layerId: String, f: PaintFloat): PaintFloat {
            val old = synchronized(kept) { kept[gl]?.get(layerId)?.get() } ?: return f
            return try { if (room(gl, f.floatingTiles.size * PLAN_BYTES_PER_TILE)) f.madeFrom(old) ?: f else f } catch (_: OutOfMemoryError) { f }
        }

        /** Room for [bytes], what is only kept for later given up first. */
        private fun room(gl: PaintLiftGl, bytes: Long): Boolean =
            gl.roomFor(bytes) || (synchronized(kept) { kept[gl]?.isNotEmpty() == true && true.also { kept.remove(gl) } } && gl.roomFor(bytes))

        /**
         * EVD-o: memory one lifted tile needs while it is picked up (the layer's tile read, the lifted paint, what stays,
         * its coverage: about 0.85 MB) and while one placement is planned (the layer under it, the moved paint and the
         * tiles to write, about 1.25 MB with the float held). Asked of [PaintLiftGl.roomFor] before the work starts.
         */
        const val LIFT_BYTES_PER_TILE = 900L * 1024
        const val PLAN_BYTES_PER_TILE = 1280L * 1024
        /** A copy: the paint and its coverage once more. */
        const val COPY_BYTES_PER_TILE = 330L * 1024

        /** [mask]'s paint on [layerId], lifted (kept in place when [keepSource]: Duplicate). */
        fun lift(gl: PaintLiftGl, layerId: String, mask: SelectionMask, keepSource: Boolean, refused: (String) -> Unit): PaintLift =
            lift(gl, listOf(layerId), mask, keepSource, {}, refused)

        /**
         * EVD-m: [mask]'s paint on the first of [layers] that has paint inside it (the active layer first, then the others
         * top to bottom: [cc.joycreator.joybrush.core.select.PaintLayerPick]). Only "no paint here" moves on to the next
         * layer; any other answer (too large, a locked layer) is that layer's. [picked] hears, on the UI thread, a layer
         * other than the first; when none has paint the first layer's words are said.
         */
        fun lift(gl: PaintLiftGl, layers: List<String>, mask: SelectionMask, keepSource: Boolean, picked: (String) -> Unit,
                 refused: (String) -> Unit): PaintLift {
            require(layers.isNotEmpty())
            return PaintLift(gl, layers.first(), refused).also { l ->
                gl.onGl {
                    var answer: PaintFloat.Lifted? = null
                    var chosen = layers.first()
                    for (id in layers) {
                        val r = if (!room(gl, mask.tileKeys.size * LIFT_BYTES_PER_TILE)) PaintFloat.Lifted.Refused(PaintFloat.MEMORY)
                            else try { PaintFloat.lift(mask, keepSource) { gl.readTile(id, it) } }
                            catch (e: OutOfMemoryError) { PaintFloat.Lifted.Refused(PaintFloat.MEMORY) }
                            catch (e: Exception) { PaintFloat.Lifted.Refused(e.message ?: "That paint can't be picked up.") }
                        if (answer == null) answer = r   // the first layer's own words, if nothing has paint
                        if (r is PaintFloat.Lifted.Refused && r.reason == PaintFloat.NO_PAINT) continue
                        answer = r; chosen = id; break
                    }
                    l.layerId = chosen
                    if (chosen != layers.first() && answer is PaintFloat.Lifted.Ok) gl.post { if (!l.dead) picked(chosen) }
                    val made = answer!!.let { a -> if (keepSource || a !is PaintFloat.Lifted.Ok) a
                        else PaintFloat.Lifted.Ok(known(gl, chosen, a.float).also { l.before = it.placed }) }
                    l.startGl({ made }, writeAtOnce = false)
                }
            }
        }

        /** [clip] put down on [layerId] moved by [h] (Paste), written at once as ONE step and floating there. */
        fun paste(gl: PaintLiftGl, layerId: String, clip: PaintClip, h: Homography, refused: (String) -> Unit): PaintLift =
            PaintLift(gl, layerId, refused).also { l ->
                val laid = clip.laid?.then(h)
                gl.onGl {
                    if (laid != null) l.before = laid
                    l.startGl({
                        if (!room(gl, clip.tiles.size * PLAN_BYTES_PER_TILE)) PaintFloat.Lifted.Refused(PaintFloat.MEMORY)
                        else PaintFloat.pasted(clip.tiles, clip.cover, if (laid == null) h else Homography.IDENTITY)
                    }, writeAtOnce = true, at = laid ?: Homography.IDENTITY)
                }
            }
    }
}
