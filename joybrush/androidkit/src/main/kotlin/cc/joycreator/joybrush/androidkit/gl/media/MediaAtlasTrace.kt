package cc.joycreator.joybrush.androidkit.gl.media

import cc.joycreator.joybrush.core.paint.Tiles

/**
 * L2 (MediaAtlasLedgerProbe): where a squeezed atlas's water first parts from a roomy one's. The probe hands over each
 * frame's tiles, a plane at a time, as [BLOCKS] x [BLOCKS] blocks (a hash of each block's bits, and its largest first and
 * second channel: for w0 the water's depth and the dampness). The roomy run is kept, the squeezed one compared as it comes.
 *
 * Two answers: the first frame a tile held by BOTH runs differs ([firstDiff], with the neighbours only the roomy run holds),
 * and tiles the squeezed atlas has let go that the roomy one keeps changing ([movedAway]): what is parked exactly stands
 * still, so such a tile comes back behind, and its neighbours read nothing meanwhile.
 */
internal class MediaAtlasTrace(private val from: Int, private val until: Int) {
    class Blocks(val hash: IntArray, val a: FloatArray, val b: FloatArray)
    private data class Id(val frame: Int, val key: Long, val plane: String)

    private val roomy = HashMap<Id, Blocks>()
    private val roomyTiles = HashMap<Int, Map<Long, String>>()
    var firstDiffFrame = -1; private set
    val firstDiff = ArrayList<String>()
    val movedAway = ArrayList<String>()
    private val moved = HashSet<Long>()
    /** Tiles away in the squeezed run that the roomy run changed between two frames, each counted once. */
    val movedAwayTiles get() = moved.size
    var compared = 0L; private set

    fun wants(frame: Int) = frame in from..until

    /** Nothing after [frame] is compared: a traced run can stop there (the whole drawing again took longer than a queue slot). */
    fun over(frame: Int) = frame >= until

    /** [tiles]: tile -> its water's state, as that run's atlas knows it. */
    fun roomy(frame: Int, tiles: Map<Long, String>, read: (Long, String) -> Blocks) {
        roomyTiles[frame] = tiles
        for (k in tiles.keys) for (p in PLANES) roomy[Id(frame, k, p)] = read(k, p)
    }

    fun squeezed(frame: Int, tiles: Map<Long, String>, read: (Long, String) -> Blocks) {
        val there = roomyTiles[frame] ?: return
        for (k in there.keys) if (k !in tiles) for (p in PLANES) {
            val now = roomy[Id(frame, k, p)] ?: continue
            val before = roomy[Id(frame - 1, k, p)] ?: continue
            val d = differ(now, before)
            if (d.isNotEmpty() && moved.add(k) && movedAway.size < KEEP)
                movedAway += "frame $frame ${name(k)} $p ${d.size} blocks, roomy says ${there[k]}, most ${most(now, d)}"
        }
        if (firstDiffFrame in 0 until frame) return   // everything after it follows from it
        for (k in tiles.keys) for (p in PLANES) {
            val r = roomy[Id(frame, k, p)] ?: continue
            val s = read(k, p); compared++
            val d = differ(r, s)
            if (d.isEmpty()) continue
            firstDiffFrame = frame
            if (firstDiff.size >= KEEP) continue
            val xs = d.map { it % BLOCKS }; val ys = d.map { it / BLOCKS }
            val gone = ArrayList<String>()
            for (dy in -1..1) for (dx in -1..1) {
                val n = Tiles.key(Tiles.tx(k) + dx, Tiles.ty(k) + dy)
                if (n != k && n in there && n !in tiles) gone += "($dx,$dy) ${there[n]}"
            }
            firstDiff += "frame $frame ${name(k)} $p ${d.size} blocks x ${xs.min()}..${xs.max()} y ${ys.min()}..${ys.max()} of $BLOCKS, " +
                "roomy ${there[k]} most ${most(r, d)}, squeezed ${tiles[k]} most ${most(s, d)}, " +
                "neighbours only the roomy run holds: ${gone.ifEmpty { listOf("none") }.joinToString()}"
        }
    }

    private fun differ(x: Blocks, y: Blocks) = x.hash.indices.filter { x.hash[it] != y.hash[it] }
    private fun name(k: Long) = "tile ${Tiles.tx(k)},${Tiles.ty(k)}"
    private fun most(b: Blocks, at: List<Int>) = "%.5f/%.5f".format(java.util.Locale.US, at.maxOf { b.a[it] }, at.maxOf { b.b[it] })

    companion object {
        const val BLOCKS = 16
        val PLANES = listOf("w0", "p0")
        private const val KEEP = 8

        /** [px]: a [side] x [side] tile, RGBA floats. */
        fun blocks(px: java.nio.FloatBuffer, side: Int): Blocks {
            val n = BLOCKS * BLOCKS; val hash = IntArray(n); val a = FloatArray(n); val b = FloatArray(n); val c = side / BLOCKS
            for (y in 0 until side) for (x in 0 until side) {
                val i = (y / c) * BLOCKS + x / c; val o = (y * side + x) * 4
                for (j in 0..3) hash[i] = hash[i] * 31 + (px.get(o + j) + 0f).toRawBits()   // + 0f: -0 and 0 are the same water
                a[i] = maxOf(a[i], px.get(o)); b[i] = maxOf(b[i], px.get(o + 1))
            }
            return Blocks(hash, a, b)
        }
    }
}
