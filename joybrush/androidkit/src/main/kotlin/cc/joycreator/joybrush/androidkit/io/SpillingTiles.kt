package cc.joycreator.joybrush.androidkit.io

import java.io.File
import java.io.RandomAccessFile

/**
 * The tiles of a save that was read back whole, kept so that a big drawing never holds all of them in memory at once (ATL-j).
 *
 * A save that reads everything (the first save of a screen, the save on leaving, a plain readback) used to hold every
 * tile's bytes in the heap until the file was written: a very large drawing (about 900 picture tiles and 200 paint tiles on
 * the Note 9's 512 MB heap) read fine and then ran out of memory while the archive was being written, and the save was
 * refused ("your previous save is kept", nothing lost, but nothing new saved either).
 *
 * Tiles are kept in memory until [keepInMemoryBytes] have been added; every tile after that goes to a spill file and is read
 * back one at a time when the archive writer takes it ([TileStream]: a save holds one tile at a time). A drawing under the
 * limit never touches the disk and behaves exactly as a plain map did. The file is removed by [finished] (the save ended,
 * written or refused) and, whatever happens, when the process ends.
 *
 * Walking [entries] works (it reads each tile from the file as it comes), so anything that was written to read every tile
 * still can; it just holds one at a time.
 */
class SpillingTiles<K>(
    private val spillDir: File?,
    private val keepInMemoryBytes: Long,
    /**
     * The same tiles are read by more than one save (the picture kept at a pause, the lines of a drawing): [finished]
     * leaves them, and the file, already unlinked, goes with the map.
     */
    private val reusable: Boolean = false,
) : AbstractMap<K, ByteArray>(), TileStream<K> {
    private class Held(val size: Int, val bytes: ByteArray?, val offset: Long)

    private val items = LinkedHashMap<K, Held>()
    private var memoryBytes = 0L
    private var file: File? = null
    private var raf: RandomAccessFile? = null
    private var fileEnd = 0L

    /** Most tile bytes ever held in memory at once; tests and the bench read it. */
    @Volatile var mostInMemory = 0L
        private set
    /** Tiles that went to the spill file. */
    val spilled: Int get() = synchronized(this) { items.values.count { it.bytes == null } }

    @Synchronized operator fun set(key: K, bytes: ByteArray) {
        items.remove(key)?.let { old -> if (old.bytes != null) memoryBytes -= old.size }
        if (spillDir == null || memoryBytes + bytes.size <= keepInMemoryBytes) {
            items[key] = Held(bytes.size, bytes, -1L)
            memoryBytes += bytes.size
            if (memoryBytes > mostInMemory) mostInMemory = memoryBytes
            return
        }
        val r = raf ?: open()
        r.seek(fileEnd)
        r.write(bytes)
        items[key] = Held(bytes.size, null, fileEnd)
        fileEnd += bytes.size
    }

    private fun open(): RandomAccessFile {
        val f = File.createTempFile("jbspill", ".tmp", spillDir)
        f.deleteOnExit()
        file = f
        // Android keeps an unlinked open file readable and frees it when the map is gone.
        if (reusable) f.delete()
        return RandomAccessFile(f, "rw").also { raf = it }
    }

    override val size: Int get() = synchronized(this) { items.size }
    override val keys: Set<K> get() = synchronized(this) { LinkedHashSet(items.keys) }
    @Synchronized override fun containsKey(key: K): Boolean = items.containsKey(key)
    @Synchronized override fun get(key: K): ByteArray? = items[key]?.let { read(it) }

    @Synchronized override fun sizeOf(key: K): Int? = items[key]?.size
    @Synchronized override fun take(key: K): ByteArray = read(items[key] ?: throw NoSuchElementException("no such tile"))

    private fun read(h: Held): ByteArray {
        h.bytes?.let { return it }
        val r = raf ?: throw JbArchiveException("a tile of this save was spilled and its file is gone")
        val out = ByteArray(h.size)
        r.seek(h.offset)
        r.readFully(out)
        return out
    }

    /** The save has ended, written or refused: the spill file is not needed any more. */
    @Synchronized override fun finished() {
        if (reusable) return
        try { raf?.close() } catch (_: java.io.IOException) { }
        raf = null
        file?.delete()
        file = null
    }

    override val entries: Set<Map.Entry<K, ByteArray>> = object : AbstractSet<Map.Entry<K, ByteArray>>() {
        override val size: Int get() = this@SpillingTiles.size
        override fun iterator(): Iterator<Map.Entry<K, ByteArray>> {
            val keyList = this@SpillingTiles.keys.iterator()
            return object : Iterator<Map.Entry<K, ByteArray>> {
                override fun hasNext() = keyList.hasNext()
                override fun next(): Map.Entry<K, ByteArray> {
                    val k = keyList.next()
                    return java.util.AbstractMap.SimpleImmutableEntry(k, this@SpillingTiles[k]!!)
                }
            }
        }
    }

    // Never by walking the tiles: a JbContents that holds this map can be logged and compared without reading a file.
    override fun toString(): String = "${size} tiles, ${spilled} spilled"
    override fun hashCode(): Int = System.identityHashCode(this)
    override fun equals(other: Any?): Boolean = this === other
}
