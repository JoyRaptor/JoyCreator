package cc.joycreator.joybrush.androidkit.io

/**
 * Tiles under other names, without reading any of them: each is taken from the map it came from (or made) only when it is
 * asked for, and stays a [TileStream] for the archive writer. A save, an export and an open of a drawing with editable
 * lines used to read every tile into one map first, which ran a 40-layer drawing out of memory on the Note 9.
 */
class Refiled<K> : AbstractMap<K, ByteArray>(), TileStream<K> {
    private class Src(val map: Map<Any?, ByteArray>?, val from: Any?, val bytes: ByteArray?, val size: Int, val make: (() -> ByteArray)?)

    private val items = LinkedHashMap<K, Src>()
    private val sources = ArrayList<TileStream<*>>()

    /** By identity: a map's own hashCode reads every tile it holds. */
    private fun from(map: Map<*, ByteArray>) { if (map is TileStream<*> && sources.none { it === map }) sources.add(map) }

    operator fun set(key: K, bytes: ByteArray) { items[key] = Src(null, null, bytes, bytes.size, null) }

    /** [key] here is [from] of [other]. */
    @Suppress("UNCHECKED_CAST")
    fun <J> takeFrom(key: K, other: Map<J, ByteArray>, from: J) {
        from(other)
        items[key] = Src(other as Map<Any?, ByteArray>, from, null, -1, null)
    }

    /** [key] is made anew each time it is asked for, [size] bytes long. */
    fun made(key: K, size: Int, make: () -> ByteArray) { items[key] = Src(null, null, null, size, make) }

    fun remove(key: K) { items.remove(key) }

    @Suppress("UNCHECKED_CAST")
    private fun stream(src: Src) = src.map as? TileStream<Any?>

    private fun read(s: Src): ByteArray = s.bytes ?: s.make?.invoke() ?: s.map!!.getValue(s.from)

    override val size: Int get() = items.size
    override val keys: Set<K> get() = items.keys
    override fun containsKey(key: K): Boolean = key in items
    override fun isEmpty(): Boolean = items.isEmpty()
    override fun get(key: K): ByteArray? = items[key]?.let(::read)
    override fun sizeOf(key: K): Int? {
        val s = items[key] ?: return null
        if (s.map == null) return s.size
        return stream(s)?.sizeOf(s.from) ?: s.map[s.from]?.size
    }
    override fun take(key: K): ByteArray {
        val s = items.getValue(key)
        return stream(s)?.take(s.from) ?: read(s)
    }
    override fun written(key: K) { items[key]?.let { stream(it)?.written(it.from) } }
    override fun finished() { sources.forEach { it.finished() } }

    override val entries: Set<Map.Entry<K, ByteArray>> = object : AbstractSet<Map.Entry<K, ByteArray>>() {
        override val size: Int get() = items.size
        override fun iterator(): Iterator<Map.Entry<K, ByteArray>> {
            val under = items.entries.iterator()
            return object : Iterator<Map.Entry<K, ByteArray>> {
                override fun hasNext() = under.hasNext()
                override fun next(): Map.Entry<K, ByteArray> {
                    val (k, s) = under.next()
                    return object : Map.Entry<K, ByteArray> {
                        override val key = k
                        override val value: ByteArray get() = read(s)
                    }
                }
            }
        }
    }

    override fun toString(): String = "$size tiles"
    override fun hashCode(): Int = System.identityHashCode(this)
    override fun equals(other: Any?): Boolean = this === other

    companion object {
        /** Every tile of [map], under its own name. */
        fun <K> of(map: Map<K, ByteArray>): Refiled<K> = Refiled<K>().also { r ->
            r.from(map)
            for (key in map.keys) r.takeFrom(key, map, key)
        }
    }
}
