package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.abs
import kotlin.math.floor

/**
 * G9: paint picked up by a Select loop, floating over its layer until the selection ends (Concepts moves whatever is
 * selected; before this a paint selection could not move at all, owner report 12-04).
 *
 * WHAT IT HOLDS. [floating] is the lifted paint (premultiplied RGBA8 tiles, [Resample.lift]) in the place it was lifted
 * FROM, and [base] is the layer WITHOUT it, for every tile the float has touched so far. Every placement is computed
 * from those two, never from the layer as it is after the last move: moving a selection over other paint and then away
 * again leaves that paint exactly as it was, and a selection moved ten times is resampled once, not ten times.
 *
 * HOW IT IS USED. [plan] says which tiles change for a placement (document -> document homography from where it was
 * lifted) and the caller writes them as ONE undo step, then calls [accept]. [clear] takes the float out (Delete). The
 * caller reads and writes tiles; nothing here touches GL, the document or history. If anything else changes the layer
 * while the float is alive, the caller must drop it (the stored [base] would be stale).
 *
 * [base] for a tile is learned the first time a placement reaches it, from the layer as it is then: a tile the float has
 * never been written to holds no floating paint, so it IS the base.
 */
class PaintFloat private constructor(
    private var floating: Map<Long, ByteArray>,
    private val base: HashMap<Long, ByteArray?>,
    private var cover: Map<Long, ByteArray>,
    written: Set<Long>,
    liftedFromLayer: Boolean = false,
    sourceCover: Map<Long, ByteArray>? = null,
) {
    /**
     * SEL-b: the selection's coverage where the paint was lifted FROM, when it was taken off the layer (empty for a paste
     * or a Duplicate, which leave the layer as it was). A layer whose tiles editable lines cross clears its paint items
     * there instead of writing a composed tile.
     */
    val sourceCover: Map<Long, ByteArray> = sourceCover ?: if (liftedFromLayer) cover else emptyMap()

    /** DAY-6: this holds more than the layer shows of it: it lies there smaller, turned or slanted, not only moved. */
    fun sharperThanItLies(): Boolean = placed.m.let { m ->
        kotlin.math.abs(m[0] - 1) + kotlin.math.abs(m[1]) + kotlin.math.abs(m[3]) + kotlin.math.abs(m[4] - 1) + kotlin.math.abs(m[6]) + kotlin.math.abs(m[7]) > 1e-9
    }

    /**
     * DAY-6: this paint, just lifted, is all that [old] put on the layer, to the byte: the same float again, holding
     * [old]'s paint where it lies. Null = it is not (painted on since, cut, undone, other paint beside it).
     */
    fun madeFrom(old: PaintFloat): PaintFloat? {
        if (!isIdentity(placed) || !aloneOnItsTiles()) return null
        val was = old.paintNow().filterValues { !allZero(it) }
        if (was.keys != floating.keys || was.any { (k, t) -> !t.contentEquals(floating[k]) }) return null
        return PaintFloat(old.floating, base, old.cover, written, sourceCover = sourceCover).also { it.placed = old.placed }
    }

    /** Where the float is now, from where it was lifted. */
    var placed: Homography = Homography.IDENTITY
        private set

    /** Tiles whose bytes in the layer include floating paint right now. */
    var written: Set<Long> = written
        private set

    /** The floating paint, for a live preview, in the place it was lifted from (draw it through [placed]). */
    val floatingTiles: Map<Long, ByteArray> get() = floating

    /** What the layer shows without the float where the float is written now: the preview draws these instead. */
    fun shownInstead(): Map<Long, ByteArray?> = written.associateWith { base[it] }

    /** One placement's answer. */
    sealed interface Plan {
        /** [changes] (null = an empty tile) must be written as ONE step, then [accept]ed. Empty = nothing changes. */
        class Changes internal constructor(val changes: Map<Long, ByteArray?>, internal val h: Homography,
                                           internal val reached: Set<Long>,
                                           /** The floating paint alone where it lands (SEL-b: a slab on a plane with lines). */
                                           val placedPaint: Map<Long, ByteArray> = emptyMap(),
                                           /** EVD-g/EVD-c: the paint (where it was lifted from) that becomes the float on [accept]. */
                                           internal val newFloating: Map<Long, ByteArray>? = null,
                                           /** EVD-g: its coverage, when that changed too (a bend). */
                                           internal val newCover: Map<Long, ByteArray>? = null) : Plan
        class Refused(val reason: String) : Plan
    }

    /**
     * The tiles that change when the float goes to [to] (from where it was lifted; a plain move lands on whole pixels). [read] gives the layer's tile as it is
     * now (null = no tile). Unchanged tiles are left out.
     */
    fun plan(to: Homography, read: (Long) -> ByteArray?): Plan {
        val h = to.wholePixels()
        val dest = destinationTiles(floating.keys, h) ?: return Plan.Refused(TOO_FAR)
        if (dest.size > MAX_DESTINATION_TILES) return Plan.Refused(TOO_LARGE)
        val warped = if (isIdentity(h)) floating else Resample.warp(floating, h, Resample.Filter.BILINEAR)
        if (warped.isEmpty() && floating.isNotEmpty()) return Plan.Refused(TOO_FAR)
        return changesFor(warped, h, read)
    }

    /**
     * EVD-g: the float bent by [map] (the Select box's Bend net, document -> document) from where it is NOW. [accept]ing
     * it makes the bent paint the new float, placed nowhere else (a later move starts from the bent paint); the layer
     * without the float stays the base, so Delete and further moves still restore what was under it.
     */
    fun planBend(map: (Double, Double) -> Pt?, read: (Long) -> ByteArray?): Plan {
        val from = placed
        val total: (Double, Double) -> Pt? = { x, y -> from.apply(Pt(x, y)).takeIf { it.x.isFinite() && it.y.isFinite() }?.let { map(it.x, it.y) } }
        val warped = Resample.warpMesh(floating, total)
        if (warped.isEmpty() && floating.isNotEmpty()) return Plan.Refused(TOO_FAR)
        if (warped.size > MAX_DESTINATION_TILES) return Plan.Refused(TOO_LARGE)
        val bentCover = alphaOnly(Resample.warpMesh(asRgba(cover), total))
        return changesFor(warped, Homography.IDENTITY, read, warped, bentCover)
    }

    /**
     * EVD-c: the float's colour shifted (hue in degrees, saturation and brightness as factors; alpha kept) where it is
     * now, as one change; [accept]ing it makes the recoloured paint the float, so later moves carry the new colour.
     */
    fun planRecolour(hueDegrees: Float, saturation: Float, brightness: Float, read: (Long) -> ByteArray?): Plan =
        planAdjust(ColourAdjust(hueDegrees, saturation, brightness), read)

    /** GOTO-b: [planRecolour] with the photo tools (contrast, levels, temperature / tint) as well. */
    fun planAdjust(adj: ColourAdjust, read: (Long) -> ByteArray?): Plan {
        val recoloured = adj.tiles(floating)
        val h = placed
        val warped = if (isIdentity(h)) recoloured else Resample.warp(recoloured, h, Resample.Filter.BILINEAR)
        if (warped.isEmpty() && recoloured.isNotEmpty()) return Plan.Refused(TOO_FAR)
        return changesFor(warped, h, read, recoloured, null)
    }

    private fun changesFor(warped: Map<Long, ByteArray>, h: Homography, read: (Long) -> ByteArray?,
                           newFloating: Map<Long, ByteArray>? = null, newCover: Map<Long, ByteArray>? = null): Plan {
        val keys = LinkedHashSet<Long>(written)
        keys += warped.keys
        if (keys.size > MAX_DESTINATION_TILES) return Plan.Refused(TOO_LARGE)
        val now = HashMap<Long, ByteArray?>()
        for (k in keys) if (k !in base) { val t = read(k); now[k] = t; base[k] = t?.copyOf() }
        val changes = LinkedHashMap<Long, ByteArray?>()
        for (k in keys) {
            val b = base[k]
            val w = warped[k]
            val after: ByteArray? = when {
                w == null -> b?.takeUnless(::allZero)
                b == null -> w.takeUnless(::allZero)
                else -> Resample.over(mapOf(k to b), mapOf(k to w))[k]
            }
            val current = if (k in now) now[k] else read(k)
            if (!same(current, after)) changes[k] = after
        }
        return Plan.Changes(changes, h, warped.keys, warped, newFloating, newCover)
    }

    /** Whether the layer holds nothing but this float: none of its paint is under or beside it on the tiles it is written to. */
    fun aloneOnItsTiles(): Boolean = written.isNotEmpty() && written.all { base[it]?.let(::allZero) ?: true }

    /** The changes of [p] were written: the float is now at its placement (after a bend: it IS the bent paint). */
    fun accept(p: Plan.Changes) {
        p.newFloating?.let { floating = it }
        p.newCover?.let { cover = it }
        placed = p.h
        written = p.reached.toSet()
    }

    /** Delete: the tiles that put the layer back to [base] where the float is written now (write as ONE step). */
    fun clear(read: (Long) -> ByteArray?): Map<Long, ByteArray?> {
        val out = LinkedHashMap<Long, ByteArray?>()
        for (k in written) {
            val b = base[k]?.takeUnless(::allZero)
            if (!same(read(k), b)) out[k] = b
        }
        return out
    }

    /** After [clear] was written: nothing floats any more. */
    fun cleared() { written = emptySet() }

    /** The floating paint where it is now (Copy). */
    fun paintNow(): Map<Long, ByteArray> =
        if (isIdentity(placed)) floating.mapValues { it.value.copyOf() } else Resample.warp(floating, placed, Resample.Filter.BILINEAR)

    /** The selection's coverage where it is now (Fill, and a fresh lift after one). Empty when it went off the map. */
    fun coverNow(): SelectionMask = warpCover(cover, placed)

    companion object {
        /**
         * Lifted tiles, and tiles one placement may write. EVD-o (collage re-run 12-17): a brought-in photo is about 80
         * tiles and a photo page keeps the photo's size up to 4096 x 4096 (EVD-p: a 4000 x 3000 page is 16 x 12 = 192
         * tiles, the biggest 256), so the old 64 refused every whole photo. A loop round the biggest page with some margin
         * reaches one tile past every edge, 18 x 18 = 324; moved, turned or bent it may reach about two thirds more. Memory is asked before the work
         * ([MEMORY] when there isn't room), so a phone with less to spare says so instead of running out.
         */
        const val MAX_SOURCE_TILES = 324
        const val MAX_DESTINATION_TILES = 480

        const val NO_PAINT = "There is no paint inside that selection on this layer."
        const val TOO_LARGE = "That's too large to move in one go. Select a smaller part."
        const val TOO_FAR = "That move goes too far to make."
        const val MEMORY = "There isn't enough memory free to move that much paint at once. Select a smaller part."

        /** [mask]'s paint lifted off the layer ([read]); kept in place when [keepSource] (Duplicate). */
        fun lift(mask: SelectionMask, keepSource: Boolean, read: (Long) -> ByteArray?): Lifted {
            if (mask.isEmpty) return Lifted.Refused(NO_PAINT)
            if (mask.tileKeys.size > MAX_SOURCE_TILES) return Lifted.Refused(TOO_LARGE)
            val src = LinkedHashMap<Long, ByteArray>()
            for (k in mask.tileKeys) read(k)?.let { src[k] = it }
            val (lifted, remaining) = Resample.lift(src, mask)
            if (lifted.isEmpty()) return Lifted.Refused(NO_PAINT)
            val base = HashMap<Long, ByteArray?>()
            for (k in src.keys) base[k] = if (keepSource) src.getValue(k).copyOf() else remaining[k]
            val cover = mask.tiles.mapValues { it.value.copyOf() }
            return Lifted.Ok(PaintFloat(lifted, base, cover, if (keepSource) emptySet() else lifted.keys.toSet(), liftedFromLayer = !keepSource))
        }

        /** The tiles [keys] land on through [h]; null = nowhere that can be written. */
        fun reach(keys: Set<Long>, h: Homography): Set<Long>? = destinationTiles(keys, h)?.toSet()

        /** Paste: a copied [paint] and its [cover] put down through [to], floating over a layer it is not in yet. */
        fun pasted(paint: Map<Long, ByteArray>, cover: SelectionMask, to: Homography = Homography.IDENTITY): Lifted {
            val h = to.wholePixels()
            if (paint.isEmpty()) return Lifted.Refused(NO_PAINT)
            val dest = destinationTiles(paint.keys, h) ?: return Lifted.Refused(TOO_FAR)
            if (dest.size > MAX_DESTINATION_TILES || paint.size > MAX_DESTINATION_TILES) return Lifted.Refused(TOO_LARGE)
            val moved = if (isIdentity(h)) paint.mapValues { it.value.copyOf() } else Resample.warp(paint, h, Resample.Filter.BILINEAR)
            if (moved.isEmpty()) return Lifted.Refused(TOO_FAR)
            return Lifted.Ok(PaintFloat(moved, HashMap(), warpCover(cover.tiles, h).tiles, emptySet()))
        }

        private fun warpCover(cover: Map<Long, ByteArray>, h: Homography): SelectionMask {
            if (isIdentity(h)) return SelectionMask(cover.mapValues { it.value.copyOf() })
            return SelectionMask(alphaOnly(Resample.warp(asRgba(cover), h, Resample.Filter.BILINEAR)))
        }

        /** Coverage tiles as grey premultiplied RGBA, so they warp as paint does. */
        private fun asRgba(cover: Map<Long, ByteArray>): Map<Long, ByteArray> = cover.mapValues { (_, c) ->
            val t = ByteArray(c.size * 4)
            for (i in c.indices) { val v = c[i]; t[i * 4] = v; t[i * 4 + 1] = v; t[i * 4 + 2] = v; t[i * 4 + 3] = v }
            t
        }

        /** Warped [asRgba] tiles back to coverage (their alpha), empty tiles dropped. */
        private fun alphaOnly(warped: Map<Long, ByteArray>): Map<Long, ByteArray> {
            val out = HashMap<Long, ByteArray>()
            for ((k, t) in warped) {
                val c = ByteArray(t.size / 4)
                var any = false
                for (i in c.indices) { c[i] = t[i * 4 + 3]; if (c[i].toInt() != 0) any = true }
                if (any) out[k] = c
            }
            return finalise(out)
        }

        /** The tiles [h] can reach from [keys], or null when a corner goes off to infinity. */
        internal fun destinationTiles(keys: Set<Long>, h: Homography): Set<Long>? {
            if (keys.isEmpty()) return emptySet()
            var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
            for (k in keys) for (cx in 0..1) for (cy in 0..1) {
                val p = h.apply(Pt((Tiles.tx(k) + cx).toDouble() * Tiles.SIZE, (Tiles.ty(k) + cy).toDouble() * Tiles.SIZE))
                if (!p.x.isFinite() || !p.y.isFinite()) return null
                minX = minOf(minX, p.x); maxX = maxOf(maxX, p.x); minY = minOf(minY, p.y); maxY = maxOf(maxY, p.y)
            }
            if (abs(minX) > 1e9 || abs(maxX) > 1e9 || abs(minY) > 1e9 || abs(maxY) > 1e9) return null
            val tx0 = floor(minX / Tiles.SIZE).toLong(); val tx1 = floor(maxX / Tiles.SIZE).toLong()
            val ty0 = floor(minY / Tiles.SIZE).toLong(); val ty1 = floor(maxY / Tiles.SIZE).toLong()
            val count = (tx1 - tx0 + 1) * (ty1 - ty0 + 1)
            if (count > MAX_DESTINATION_TILES) return (0 until MAX_DESTINATION_TILES + 1).map { it.toLong() }.toSet()
            val out = HashSet<Long>()
            for (ty in ty0..ty1) for (tx in tx0..tx1) out += Tiles.key(tx.toInt(), ty.toInt())
            return out
        }

        private fun isIdentity(h: Homography): Boolean {
            val i = Homography.IDENTITY.m
            for (n in 0 until 9) if (abs(h.m[n] - i[n]) > 1e-12) return false
            return true
        }

        private fun allZero(t: ByteArray): Boolean { for (b in t) if (b.toInt() != 0) return false; return true }

        private fun same(a: ByteArray?, b: ByteArray?): Boolean {
            val an = a == null || allZero(a)
            val bn = b == null || allZero(b)
            if (an || bn) return an && bn
            return a!!.contentEquals(b!!)
        }
    }

    /** What a lift gives. */
    sealed interface Lifted {
        class Ok(val float: PaintFloat) : Lifted
        class Refused(val reason: String) : Lifted
    }
}
