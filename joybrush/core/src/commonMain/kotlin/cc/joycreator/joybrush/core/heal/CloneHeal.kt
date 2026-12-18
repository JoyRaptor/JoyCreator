package cc.joycreator.joybrush.core.heal

import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * GOTO-e (12-17): the clone brush and the heal brushes, on the CPU, as one change to a layer's tiles.
 *
 * A stroke is a list of dab centres with one radius. Every dab copies a soft disc of the layer from ([dx], [dy]) away (the
 * source point the person set, kept at the same distance from the brush as it moves, like every painting app's clone
 * stamp). The source is always the layer as it was before the stroke, so a stroke that passes over what it already copied
 * never smears it.
 *
 * Heal takes the source's texture and the destination's tone: the copied pixels are shifted by a smooth correction that
 * equals (destination - source) on the ring just outside the brushed area and is filled in across it by relaxation (a
 * membrane, the classic seamless-clone recipe), so a patch of clean skin or paper takes on the colour and light around
 * the blemish. Spot heal is heal with the source found automatically: of eight places around the brushed area, the one
 * whose surroundings match the ring best.
 *
 * Tiles are premultiplied RGBA8, [Tiles.SIZE] a side. Pure and thread-safe: [read] is the only way in.
 */
object CloneHeal {

    /** How much a stroke may cover, so a huge brush on a phone stays a pause, not a freeze: 2048 x 2048 px. */
    const val MAX_AREA = 2048 * 2048

    /** Why nothing was done, in words, or the changed tiles. */
    sealed interface Result {
        data class Changed(val tiles: Map<Long, ByteArray>, val bounds: IntArray) : Result
        data class Refused(val sentence: String) : Result
    }

    /**
     * The stroke's tiles. [hardness] 0..1: 1 a hard-edged disc, 0 a disc that fades from its centre. [heal] adds the tone
     * correction. [read] gives the target layer's tile bytes (null = empty); [sample] what is copied and matched: by default
     * the same layer, in the app the picture as it shows through the layer (it and the layers under it, [over]), so a clone
     * on an empty layer above a photo copies the photo onto that layer.
     */
    fun stroke(
        read: (Long) -> ByteArray?,
        dabs: List<Pair<Double, Double>>,
        radius: Double,
        dx: Double,
        dy: Double,
        hardness: Double = 0.6,
        heal: Boolean = false,
        sample: (Long) -> ByteArray? = read,
    ): Result {
        if (dabs.isEmpty() || !(radius >= 1.0)) return Result.Refused("Nothing was brushed.")
        if (abs(dx) < 1.0 && abs(dy) < 1.0) return Result.Refused("Set a source first: long-press where to copy from.")
        val pad = if (heal) 3 else 1
        val x0 = floor(dabs.minOf { it.first } - radius).toInt() - pad
        val y0 = floor(dabs.minOf { it.second } - radius).toInt() - pad
        val x1 = floor(dabs.maxOf { it.first } + radius).toInt() + 1 + pad
        val y1 = floor(dabs.maxOf { it.second } + radius).toInt() + 1 + pad
        val w = x1 - x0
        val h = y1 - y0
        if (w.toLong() * h > MAX_AREA) return Result.Refused("That stroke covers too much at once. Brush a smaller part, then the next.")
        val cover = coverage(dabs, radius, hardness, x0, y0, w, h)
        val ix = dx.roundToInt()
        val iy = dy.roundToInt()
        val pixels = Pixels(sample)
        val layer = if (sample === read) pixels else Pixels(read)
        // source and destination as seen, and the layer's own paint under the brush; premultiplied floats, 4 per pixel
        val src = FloatArray(w * h * 4)
        val seen = FloatArray(w * h * 4)
        val dst = if (sample === read) seen else FloatArray(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val o = (y * w + x) * 4
            pixels.get(x0 + x + ix, y0 + y + iy, src, o)
            pixels.get(x0 + x, y0 + y, seen, o)
            if (dst !== seen) layer.get(x0 + x, y0 + y, dst, o)
        }
        val patch = if (heal) healed(src, seen, cover, w, h) else src
        // blend into the layer: out = dst + (patch - dst) * cover
        val out = HashMap<Long, ByteArray>()
        for (y in 0 until h) for (x in 0 until w) {
            val c = cover[y * w + x]
            if (c <= 0f) continue
            val gx = x0 + x; val gy = y0 + y
            val key = Tiles.key((gx).floorDiv(Tiles.SIZE), (gy).floorDiv(Tiles.SIZE))
            val tile = out.getOrPut(key) { read(key)?.copyOf() ?: ByteArray(Tiles.SIZE * Tiles.SIZE * 4) }
            val t = ((gy).mod(Tiles.SIZE) * Tiles.SIZE + (gx).mod(Tiles.SIZE)) * 4
            val o = (y * w + x) * 4
            val a = (dst[o + 3] + (patch[o + 3] - dst[o + 3]) * c).coerceIn(0f, 255f)
            for (k in 0 until 3) {
                val v = (dst[o + k] + (patch[o + k] - dst[o + k]) * c).coerceIn(0f, a)   // premultiplied: never above alpha
                tile[t + k] = v.roundToInt().toByte()
            }
            tile[t + 3] = a.roundToInt().toByte()
        }
        val changed = out.filter { (key, bytes) -> !(read(key)?.contentEquals(bytes) ?: Tiles.isBlank(bytes)) }
        return Result.Changed(changed, intArrayOf(x0, y0, w, h))
    }

    /**
     * The picture as layers show it: [layers] bottom first, each a tile read and its opacity, laid over one another
     * (premultiplied source-over; blend modes are not applied, so a Multiply layer samples as Normal). Tiles are composed
     * once and kept. Null where every layer is empty.
     */
    fun over(layers: List<Pair<Float, (Long) -> ByteArray?>>): (Long) -> ByteArray? {
        if (layers.size == 1 && layers[0].first >= 1f) return layers[0].second
        val made = HashMap<Long, ByteArray?>()
        return { key ->
            made.getOrPut(key) {
                var out: ByteArray? = null
                for ((opacity, read) in layers) {
                    val tile = read(key) ?: continue
                    val o = opacity.coerceIn(0f, 1f)
                    if (o <= 0f) continue
                    val base = out ?: ByteArray(Tiles.SIZE * Tiles.SIZE * 4).also { out = it }
                    var i = 0
                    while (i < base.size) {
                        val sa = (tile[i + 3].toInt() and 255) * o
                        if (sa > 0f) {
                            val keep = 1f - sa / 255f
                            for (k in 0 until 4) {
                                val sv = (tile[i + k].toInt() and 255) * o
                                val dv = (base[i + k].toInt() and 255)
                                base[i + k] = (sv + dv * keep).roundToInt().coerceIn(0, 255).toByte()
                            }
                        }
                        i += 4
                    }
                }
                out
            }
        }
    }

    /**
     * Spot heal's source: the offset (about two radii away, in one of eight directions) whose ring of pixels matches the
     * ring around the brushed area best, so the patch comes from the most alike surroundings. Null when nothing is there.
     */
    fun autoSource(read: (Long) -> ByteArray?, dabs: List<Pair<Double, Double>>, radius: Double): Pair<Double, Double>? {
        if (dabs.isEmpty() || !(radius >= 1.0)) return null
        val cx0 = dabs.minOf { it.first } - radius; val cx1 = dabs.maxOf { it.first } + radius
        val cy0 = dabs.minOf { it.second } - radius; val cy1 = dabs.maxOf { it.second } + radius
        val reach = max(cx1 - cx0, cy1 - cy0) * 0.6 + radius
        val pixels = Pixels(read)
        // ring samples: points just outside the area's box, every few px
        val ring = ArrayList<Pair<Int, Int>>()
        val step = max(2, (radius / 4).toInt())
        val rx0 = floor(cx0).toInt() - 3; val rx1 = floor(cx1).toInt() + 3
        val ry0 = floor(cy0).toInt() - 3; val ry1 = floor(cy1).toInt() + 3
        for (x in rx0..rx1 step step) { ring += x to ry0; ring += x to ry1 }
        for (y in ry0..ry1 step step) { ring += rx0 to y; ring += rx1 to y }
        val a = FloatArray(4); val b = FloatArray(4)
        var best: Pair<Double, Double>? = null
        var bestCost = Double.MAX_VALUE
        for (d in 0 until 8) {
            val ang = d * kotlin.math.PI / 4
            val ox = kotlin.math.cos(ang) * reach; val oy = kotlin.math.sin(ang) * reach
            val ix = ox.roundToInt(); val iy = oy.roundToInt()
            var cost = 0.0; var empty = 0
            for ((x, y) in ring) {
                pixels.get(x, y, a, 0); pixels.get(x + ix, y + iy, b, 0)
                if (b[3] == 0f && a[3] > 0f) empty++
                for (k in 0 until 4) { val e = (a[k] - b[k]).toDouble(); cost += e * e }
            }
            // also the inside of the source must not be empty where the destination has paint
            pixels.get(((cx0 + cx1) / 2 + ox).roundToInt(), ((cy0 + cy1) / 2 + oy).roundToInt(), b, 0)
            if (b[3] == 0f) empty += ring.size / 4
            cost += empty * 255.0 * 255.0 * 4
            if (cost < bestCost) { bestCost = cost; best = ox to oy }
        }
        return best
    }

    /** Max of soft discs: 1 inside hardness x radius, falling smoothly to 0 at the radius. */
    internal fun coverage(dabs: List<Pair<Double, Double>>, radius: Double, hardness: Double, x0: Int, y0: Int, w: Int, h: Int): FloatArray {
        val cover = FloatArray(w * h)
        val inner = radius * hardness.coerceIn(0.0, 0.98)
        for ((cx, cy) in dabs) {
            val ax = max(0, floor(cx - radius).toInt() - x0); val bx = min(w - 1, floor(cx + radius).toInt() + 1 - x0)
            val ay = max(0, floor(cy - radius).toInt() - y0); val by = min(h - 1, floor(cy + radius).toInt() + 1 - y0)
            for (y in ay..by) for (x in ax..bx) {
                val ddx = x0 + x + 0.5 - cx; val ddy = y0 + y + 0.5 - cy
                val r = sqrt(ddx * ddx + ddy * ddy)
                if (r >= radius) continue
                val v = if (r <= inner) 1.0 else {
                    val t = (r - inner) / (radius - inner)
                    1.0 - t * t * (3 - 2 * t)
                }
                val i = y * w + x
                if (v > cover[i]) cover[i] = v.toFloat()
            }
        }
        return cover
    }

    /**
     * [src] shifted by the membrane: (dst - src) on the boundary (pixels next to the brushed area but outside it), relaxed
     * across the inside. Solved on a grid [GRID] times coarser, then sampled back up smoothly.
     */
    private fun healed(src: FloatArray, dst: FloatArray, cover: FloatArray, w: Int, h: Int): FloatArray {
        val gw = (w + GRID - 1) / GRID + 1
        val gh = (h + GRID - 1) / GRID + 1
        val fixed = BooleanArray(gw * gh)
        val field = FloatArray(gw * gh * 4)
        val count = IntArray(gw * gh)
        // boundary values: average (dst - src) of the outside pixels in each grid cell
        for (y in 0 until h) for (x in 0 until w) {
            if (cover[y * w + x] > 0f) continue
            val g = (y / GRID) * gw + x / GRID
            val o = (y * w + x) * 4
            for (k in 0 until 4) field[g * 4 + k] += dst[o + k] - src[o + k]
            count[g]++
        }
        for (g in 0 until gw * gh) if (count[g] > 0) { fixed[g] = true; for (k in 0 until 4) field[g * 4 + k] /= count[g] }
        // cells with no outside pixel at all start at the mean boundary value, then relax
        val mean = FloatArray(4); var n = 0
        for (g in 0 until gw * gh) if (fixed[g]) { for (k in 0 until 4) mean[k] += field[g * 4 + k]; n++ }
        if (n == 0) return src
        for (k in 0 until 4) mean[k] /= n
        for (g in 0 until gw * gh) if (!fixed[g]) for (k in 0 until 4) field[g * 4 + k] = mean[k]
        val next = field.copyOf()
        repeat(ITERATIONS) {
            for (gy in 0 until gh) for (gx in 0 until gw) {
                val g = gy * gw + gx
                if (fixed[g]) continue
                for (k in 0 until 4) {
                    var s = 0f; var c = 0
                    if (gx > 0) { s += field[(g - 1) * 4 + k]; c++ }
                    if (gx < gw - 1) { s += field[(g + 1) * 4 + k]; c++ }
                    if (gy > 0) { s += field[(g - gw) * 4 + k]; c++ }
                    if (gy < gh - 1) { s += field[(g + gw) * 4 + k]; c++ }
                    next[g * 4 + k] = s / c
                }
            }
            next.copyInto(field)
        }
        val out = src.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            if (cover[y * w + x] <= 0f) continue
            val fx = (x + 0.5f) / GRID - 0.5f; val fy = (y + 0.5f) / GRID - 0.5f
            val gx = fx.toInt().coerceIn(0, gw - 2); val gy = fy.toInt().coerceIn(0, gh - 2)
            val tx = (fx - gx).coerceIn(0f, 1f); val ty = (fy - gy).coerceIn(0f, 1f)
            val o = (y * w + x) * 4
            for (k in 0 until 4) {
                val a = field[(gy * gw + gx) * 4 + k]; val b = field[(gy * gw + gx + 1) * 4 + k]
                val c = field[((gy + 1) * gw + gx) * 4 + k]; val d = field[((gy + 1) * gw + gx + 1) * 4 + k]
                val v = (a + (b - a) * tx) + ((c + (d - c) * tx) - (a + (b - a) * tx)) * ty
                out[o + k] = src[o + k] + v
            }
            out[o + 3] = out[o + 3].coerceIn(0f, 255f)
        }
        return out
    }

    private const val GRID = 4
    private const val ITERATIONS = 300

    /** Pixel reads with the last tile kept, so a run along a row does not look up its tile every time. */
    private class Pixels(private val read: (Long) -> ByteArray?) {
        private var lastKey = Long.MIN_VALUE
        private var last: ByteArray? = null
        fun get(x: Int, y: Int, into: FloatArray, at: Int) {
            val key = Tiles.key((x).floorDiv(Tiles.SIZE), (y).floorDiv(Tiles.SIZE))
            if (key != lastKey) { lastKey = key; last = read(key) }
            val t = last
            if (t == null) { into[at] = 0f; into[at + 1] = 0f; into[at + 2] = 0f; into[at + 3] = 0f; return }
            val o = ((y).mod(Tiles.SIZE) * Tiles.SIZE + (x).mod(Tiles.SIZE)) * 4
            for (k in 0 until 4) into[at + k] = (t[o + k].toInt() and 0xFF).toFloat()
        }
    }
}
