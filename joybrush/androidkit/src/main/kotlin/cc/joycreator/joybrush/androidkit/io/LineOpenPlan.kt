package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.vector.CelLayout

/**
 * Editable lines v1 + v1.2 H13: how an opened drawing's line payload maps onto the engine, with no line replayed. Pure.
 *
 *  - a tile a LOOK is saved for shows its look, and its tile file is the base under the items;
 *  - a tile with a slab stack but no look (a cel of slabs alone) shows nothing yet: its tile file is the base, and the
 *    engine composes base + slabs on load ([composeKeys]);
 *  - every other tile is plain, and not this plan's business.
 *
 * Tile names are the document's "tx_ty". A transparent base is absent (an absent base on a crossed tile means transparent).
 */
class LineOpenPlan private constructor(
    /** Tiles the items own: their tile file is a base (or a bottom slab), never the picture. */
    val itemTiles: Set<Triple<String, String, String>>,
    /** Base of every item-crossed tile that has a non-transparent one. */
    val bases: Map<Triple<String, String, String>, ByteArray>,
    /** Upper slabs: (layer, cel, name, seq) to its operator and bytes. */
    val slabs: Map<SlabKey, Pair<String, ByteArray>>,
    /** Slab tiles with no look: their screen tile is composed from base + slabs. */
    val composeKeys: Set<Triple<String, String, String>>,
    val records: Map<Pair<String, String>, List<StrokeRecord>>,
    private val slabOps: Map<SlabKey, String>,
) {
    /** [key]'s operator, without reading its bytes. */
    fun slabOp(key: SlabKey): String = slabOps.getValue(key)

    companion object {
        fun of(contents: JbContents): LineOpenPlan {
            val ops = HashMap<Triple<String, String, String>, Map<Long, String>>()
            for (layer in contents.doc.layers) for (cel in layer.cels) {
                for ((name, stack) in CelLayout.stacks(cel)) if (stack.size > 1) {
                    ops[Triple(layer.id, cel.id, name)] = stack.drop(1).associate { it.seq to it.op }
                }
            }
            val itemTiles = LinkedHashSet<Triple<String, String, String>>()
            val bases = Refiled<Triple<String, String, String>>()
            val compose = LinkedHashSet<Triple<String, String, String>>()
            // By key: the tiles may still be in the file (JbArchive.openDeferringMedia), and only the ones under items
            // are needed here.
            for (at in contents.tiles.keys) {
                val stacked = at in ops
                if (at !in contents.looks && !stacked) continue
                itemTiles += at
                if (!Tiles.isBlank(contents.tiles.getValue(at))) bases.takeFrom(at, contents.tiles, at)
                if (stacked && at !in contents.looks) compose += at
            }
            val slabOps = LinkedHashMap<SlabKey, String>()
            for (key in contents.slabs.keys) {
                slabOps[key] = ops[Triple(key.layerId, key.celId, key.key)]?.get(key.seq)
                    ?: throw JbArchiveException("a pixel slab at seq ${key.seq} on tile \"${key.key}\" is not in its cel's list")
            }
            val slabs = SlabPictures(slabOps, contents.slabs)
            return LineOpenPlan(itemTiles, bases, slabs, compose, contents.strokes.filterValues { it.isNotEmpty() }, slabOps)
        }

        /**
         * Why this screen cannot open [contents]' pixel slabs ("this drawing has …"); null = it can (v1.2 H13). The
         * archive has already checked that every declared slab has its bytes and that no slab shares a line's seq; this
         * adds what the engine composes: a stack starts with its plain bottom (seq 0), each upper slab's operator is one
         * the engine applies, and one seq means one operator across a cel's tiles (a slab is ONE item).
         */
        fun refusal(contents: JbContents): String? {
            // Declared and carried must match exactly, as for looks: a header without its bodies (or bodies without a
            // header) is half-written.
            val declared = contents.doc.layers.flatMap { l ->
                DocOps.storedCels(l).flatMap { c -> c.slabs.filter { it.seq >= 1 }.map { SlabKey(l.id, c.id, it.key, it.seq) } }
            }.toSet()
            if (declared != contents.slabs.keys) return "this drawing's pixel slabs do not match what it lists"
            if (contents.slabs.keys.any { DeferredMedia.sizeIn(contents.slabs, it) != TILE_BYTES }) return "a pixel slab in this drawing has the wrong size"
            for (layer in contents.doc.layers) for (cel in DocOps.storedCels(layer)) {
                if (cel.slabs.any { it.key !in cel.tiles }) return "this drawing has a pixel slab on a tile it does not list"
            }
            for (layer in contents.doc.layers) for (cel in layer.cels) {
                if (cel.slabs.isEmpty()) continue
                val opOfSeq = HashMap<Long, String>()
                for ((_, stack) in CelLayout.stacks(cel)) {
                    val bottom = stack.first()
                    if (bottom.seq != CelLayout.BASE_SEQ || bottom.op != "normal") return "this drawing has a pixel slab stack that does not start from its tile, which this screen cannot show yet"
                    for (s in stack.drop(1)) {
                        if (s.seq < 1) return "this drawing has a pixel slab out of order, which this screen cannot show yet"
                        if (s.op !in OPERATORS) return "this drawing has a pixel slab with the ${s.op} operator, which this screen cannot show yet"
                        if (opOfSeq.getOrPut(s.seq) { s.op } != s.op) return "this drawing has a pixel slab with two operators, which this screen cannot show yet"
                    }
                }
            }
            return null
        }

        /** The operators the engine composes a slab with (NativeLines.OPERATORS). */
        private val OPERATORS = setOf("normal", "erase", "behind", "multiply", "screen")
    }
}

/** Each slab's operator and bytes, the bytes read when asked for. */
private class SlabPictures(private val ops: Map<SlabKey, String>, private val bytes: Map<SlabKey, ByteArray>) :
    AbstractMap<SlabKey, Pair<String, ByteArray>>() {
    override val size: Int get() = ops.size
    override val keys: Set<SlabKey> get() = ops.keys
    override fun containsKey(key: SlabKey): Boolean = key in ops
    override fun get(key: SlabKey): Pair<String, ByteArray>? = ops[key]?.let { it to bytes.getValue(key) }
    override val entries: Set<Map.Entry<SlabKey, Pair<String, ByteArray>>>
        get() = object : AbstractSet<Map.Entry<SlabKey, Pair<String, ByteArray>>>() {
            override val size: Int get() = ops.size
            override fun iterator(): Iterator<Map.Entry<SlabKey, Pair<String, ByteArray>>> {
                val names = ops.keys.iterator()
                return object : Iterator<Map.Entry<SlabKey, Pair<String, ByteArray>>> {
                    override fun hasNext() = names.hasNext()
                    override fun next(): Map.Entry<SlabKey, Pair<String, ByteArray>> {
                        val k = names.next()
                        return java.util.AbstractMap.SimpleImmutableEntry(k, get(k)!!)
                    }
                }
            }
        }
}
