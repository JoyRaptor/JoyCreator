package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.doc.SlabRef
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * What the engine holds of one plane's items at the moment of a save (editable lines v1 + v1.2). Tile keys are the
 * document's "tx_ty" names so the mapping stays pure.
 */
class PlaneItems(
    val layerId: String,
    val celId: String,
    /** The plane's lines in seq order. */
    val records: List<StrokeRecord>,
    /** Every tile some item crosses. */
    val crossed: Set<String>,
    /** The base (what was under the first item) of the tiles that have one that is not transparent. */
    val bases: Map<String, ByteArray>,
    /** The plane's pixel slabs above the base: seq to its operator and one tile of bytes per tile it crosses. */
    val slabs: Map<Long, SlabBytes>,
)

class SlabBytes(val op: String, val tiles: Map<String, ByteArray>)

/**
 * Editable lines into a board snapshot (Codex's document v11 layout, unchanged; NATIVE_LINES_V1 + V12 H13). Pure.
 *
 *  - `Cel.tiles` + the tile files = the BOTTOM slab: the base for tiles items cross (transparent bases are not written
 *    unless a slab sits above, because a stack needs its bottom), else the plain tile;
 *  - `Cel.looks` + look files = the composed tile of every tile items cross, for a cel that has lines (a cel of slabs
 *    alone keeps no look: the document says a look is only for tiles lines cross, and the drawing composes them on open);
 *  - `Cel.slabs` + slab files = the WHOLE stack (seq 0 first, then each slab above) of every tile a slab sits on;
 *  - `strokes.jbs` = the records; `JbDocument.brushes` = the frozen brushes.
 */
object LineSaveMapping {
    fun apply(c: JbContents, planes: List<PlaneItems>, brushes: Map<String, BrushPreset>,
              brushAssets: Map<String, FrozenBrushPngs> = c.brushAssets): JbContents {
        // A plane whose cel the document does not have is history only (a deleted layer or frame): it is never written.
        val docCels = c.doc.layers.flatMap { l -> l.cels.map { l.id to it.id } }.toSet()
        val live = planes.filter { (it.layerId to it.celId) in docCels && (it.records.isNotEmpty() || it.slabs.isNotEmpty()) }
        if (live.isEmpty()) return c
        val images = brushAssets.filterKeys { it in brushes }.toMap()
        FrozenBrushAssets.prepare(brushes, images, retainEntries = false)
        // By name, not by bytes: a big drawing's tiles lie on disk or the graphics chip until the file is written.
        val tiles = Refiled(c.tiles)
        val looks = Refiled(c.looks)
        val empty = ByteArray(TILE_BYTES)
        val strokes = LinkedHashMap(c.strokes)
        val slabFiles = LinkedHashMap(c.slabs)
        val celLooks = HashMap<Pair<String, String>, MutableList<String>>()
        val celStacks = HashMap<Pair<String, String>, MutableList<SlabRef>>()
        for (plane in live) {
            val cel = plane.layerId to plane.celId
            val hasLines = plane.records.isNotEmpty()
            if (hasLines) strokes[cel] = plane.records
            val above = HashMap<String, MutableList<SlabRef>>()
            for ((seq, slab) in plane.slabs.toSortedMap()) for ((name, bytes) in slab.tiles) {
                slabFiles[SlabKey(plane.layerId, plane.celId, name, seq)] = bytes
                above.getOrPut(name) { ArrayList() } += SlabRef(name, seq, slab.op)
            }
            for (name in (plane.crossed + above.keys).sorted()) {
                val at = Triple(plane.layerId, plane.celId, name)
                val shown = at in c.tiles
                val base = plane.bases[name]
                val stack = above[name]
                if (stack == null) {
                    // Lines only: the tile file is the base; the look is what the screen shows.
                    if (!shown && base == null) continue                  // nothing under, nothing on top
                    if (shown) looks.takeFrom(at, c.tiles) else looks[at] = empty   // a look that erased everything is still a look
                    celLooks.getOrPut(cel) { ArrayList() }.add(name)
                    if (base != null) tiles[at] = base else tiles.remove(at)
                } else {
                    // A slab sits here: the bottom of the stack is the base (a transparent one is written out in full).
                    if (hasLines) {
                        if (shown) looks.takeFrom(at, c.tiles) else looks[at] = empty
                        celLooks.getOrPut(cel) { ArrayList() }.add(name)
                    }
                    tiles[at] = base ?: empty
                    celStacks.getOrPut(cel) { ArrayList() } += SlabRef(name, 0L, "normal")
                    celStacks.getValue(cel) += stack.sortedBy { it.seq }
                }
            }
        }
        val layers = c.doc.layers.map { layer ->
            layer.copy(cels = layer.cels.map { cel ->
                val at = layer.id to cel.id
                if (at !in strokes && at !in celStacks) cel else cel.copy(
                    tiles = tiles.keys.filter { it.first == layer.id && it.second == cel.id }.map { it.third }.sorted(),
                    looks = celLooks[at].orEmpty().sorted(),
                    strokesFile = if (at in strokes) "strokes.jbs" else null,
                    slabs = celStacks[at].orEmpty().sortedWith(compareBy({ it.key }, { it.seq })),
                )
            })
        }
        val doc = c.doc.copy(layers = layers, brushes = brushes.keys.sorted(), version = maxOf(c.doc.version, 11))
        return c.copy(doc = doc, tiles = tiles, looks = looks, strokes = strokes, slabs = slabFiles, brushes = brushes, brushAssets = images)
    }
}

/**
 * [from]'s tiles under the names a save files them by, plus the tiles it adds, without reading any of [from]'s: still a
 * [TileStream], so the writer takes each one as its turn comes (a tile left in a spill file or on the graphics chip
 * stays there until then). Reading every tile here ran a 40-layer drawing out of memory on the Note 9.
 */
internal class Refiled(private val from: Map<Triple<String, String, String>, ByteArray>) :
    AbstractMap<Triple<String, String, String>, ByteArray>(), TileStream<Triple<String, String, String>> {
    private class Src(val map: Map<Triple<String, String, String>, ByteArray>?, val bytes: ByteArray?)

    private val items = LinkedHashMap<Triple<String, String, String>, Src>()
    private val sources = LinkedHashSet<Map<Triple<String, String, String>, ByteArray>>()

    init {
        sources.add(from)
        for (key in from.keys) items[key] = Src(from, null)
    }

    operator fun set(key: Triple<String, String, String>, bytes: ByteArray) { items[key] = Src(null, bytes) }

    /** [key] here is [key] of [other]. */
    fun takeFrom(key: Triple<String, String, String>, other: Map<Triple<String, String, String>, ByteArray>) {
        sources.add(other)
        items[key] = Src(other, null)
    }

    fun remove(key: Triple<String, String, String>) { items.remove(key) }

    @Suppress("UNCHECKED_CAST")
    private fun stream(map: Map<Triple<String, String, String>, ByteArray>) = map as? TileStream<Triple<String, String, String>>

    override val size: Int get() = items.size
    override val keys: Set<Triple<String, String, String>> get() = items.keys
    override fun containsKey(key: Triple<String, String, String>): Boolean = key in items
    override fun get(key: Triple<String, String, String>): ByteArray? = items[key]?.let { it.bytes ?: it.map!![key] }
    override fun sizeOf(key: Triple<String, String, String>): Int? =
        items[key]?.let { s -> s.bytes?.size ?: stream(s.map!!)?.sizeOf(key) ?: s.map!![key]?.size }
    override fun take(key: Triple<String, String, String>): ByteArray {
        val s = items.getValue(key)
        return s.bytes ?: stream(s.map!!)?.take(key) ?: s.map!!.getValue(key)
    }
    override fun written(key: Triple<String, String, String>) { items[key]?.map?.let { stream(it)?.written(key) } }
    override fun finished() { sources.forEach { stream(it)?.finished() } }

    override val entries: Set<Map.Entry<Triple<String, String, String>, ByteArray>> =
        object : AbstractSet<Map.Entry<Triple<String, String, String>, ByteArray>>() {
            override val size: Int get() = items.size
            override fun iterator(): Iterator<Map.Entry<Triple<String, String, String>, ByteArray>> {
                val names = items.keys.iterator()
                return object : Iterator<Map.Entry<Triple<String, String, String>, ByteArray>> {
                    override fun hasNext() = names.hasNext()
                    override fun next(): Map.Entry<Triple<String, String, String>, ByteArray> {
                        val k = names.next()
                        return java.util.AbstractMap.SimpleImmutableEntry(k, this@Refiled[k]!!)
                    }
                }
            }
        }

    override fun toString(): String = "$size tiles"
    override fun hashCode(): Int = System.identityHashCode(this)
    override fun equals(other: Any?): Boolean = this === other
}
