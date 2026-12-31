package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/** [Resample] word for word as it was before it kept hold of its tiles: what [ResampleSameBytesTest] measures by. */
internal object ResampleBefore {

    enum class Filter {
        /** The one source pixel whose square holds the point. Pixel art stays pixel art. */
        NEAREST,

        /** Weighted average of the four source pixels around the point, on premultiplied channels. */
        BILINEAR,
    }

    fun warp(src: Map<Long, ByteArray>, h: Homography, filter: Filter): Map<Long, ByteArray> {
        for (entry in src) {
            require(entry.value.size == TILE_BYTES) {
                "tile ${Tiles.tx(entry.key)},${Tiles.ty(entry.key)} is ${entry.value.size} bytes, not $TILE_BYTES"
            }
        }
        val inverse = h.inverse() ?: return emptyMap()

        // The destination bounding box. Computed over the source's NON-EMPTY tiles, because a
        // document that has been scrolled round keeps all-zero tiles around and their corners say
        // nothing about where anything went.
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        var seen = false
        for (entry in src) {
            if (allZero(entry.value)) continue
            seen = true
            val originX = Tiles.tx(entry.key).toDouble() * Tiles.SIZE
            val originY = Tiles.ty(entry.key).toDouble() * Tiles.SIZE
            for (corner in CORNER_UNITS) {
                val p = h.apply(
                    Pt(originX + corner.x * Tiles.SIZE, originY + corner.y * Tiles.SIZE),
                )
                if (!p.x.isFinite() || !p.y.isFinite()) return emptyMap()
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        if (!seen) return emptyMap()

        // Everything is refused BEFORE an Int is made of it. A corner at 1e300 floors to
        // Int.MIN_VALUE, and every index after that is a wrap rather than an answer — the same
        // failure `Lasso.rasterise` is careful about, for the same reason.
        if (abs(minX) > ADDRESS_LIMIT || abs(maxX) > ADDRESS_LIMIT) return emptyMap()
        if (abs(minY) > ADDRESS_LIMIT || abs(maxY) > ADDRESS_LIMIT) return emptyMap()
        if (maxX - minX > MAX_SELECT_SPAN || maxY - minY > MAX_SELECT_SPAN) return emptyMap()

        val tx0 = floor(minX / Tiles.SIZE).toInt()
        val tx1 = floor(maxX / Tiles.SIZE).toInt()
        val ty0 = floor(minY / Tiles.SIZE).toInt()
        val ty1 = floor(maxY / Tiles.SIZE).toInt()

        val out = LinkedHashMap<Long, ByteArray>()
        val one = DoubleArray(4)
        val point = DoubleArray(2)
        val scratch = ByteArray(16)
        for (ty in ty0..ty1) {
            for (tx in tx0..tx1) {
                // The minification factor is a property of the TILE, measured once at its centre,
                // not of the pixel. A document warped by a corner-pin has a factor that changes
                // across itself, and measuring per pixel would cost a 2x2 determinant a quarter of
                // a million times to reach the same answer to within a few percent.
                val minifying = if (filter == Filter.BILINEAR) {
                    val centreX = tx.toDouble() * Tiles.SIZE + Tiles.SIZE / 2.0
                    val centreY = ty.toDouble() * Tiles.SIZE + Tiles.SIZE / 2.0
                    sampleSpan(inverse, centreX, centreY) > MINIFY_SIGMA
                } else {
                    false
                }
                val tile = ByteArray(TILE_BYTES)
                val originX = tx * Tiles.SIZE
                val originY = ty * Tiles.SIZE
                for (row in 0 until Tiles.SIZE) {
                    val dy = (originY + row) + 0.5
                    for (col in 0 until Tiles.SIZE) {
                        val dx = (originX + col) + 0.5
                        val at = (row * Tiles.SIZE + col) * 4
                        if (minifying) {
                            var total = 0.0
                            var totalG = 0.0
                            var totalB = 0.0
                            var totalA = 0.0
                            for (subY in 0 until 3) {
                                for (subX in 0 until 3) {
                                    // The offset is added to the DESTINATION pixel and the result is
                                    // mapped back, not the other way round: the grid is a box across
                                    // the destination pixel, and a perspective map turns that box
                                    // into a quadrilateral on the way in. Adding the offset to the
                                    // source point instead is a subtly different filter which agrees
                                    // with this one for every affine map and disagrees for exactly
                                    // the corner-pin this whole class exists for.
                                    mapPoint(
                                        inverse,
                                        dx + SUBSAMPLE_OFFSETS[subX],
                                        dy + SUBSAMPLE_OFFSETS[subY],
                                        point,
                                    )
                                    sample(src, point[0], point[1], filter, scratch, one)
                                    total += one[0]
                                    totalG += one[1]
                                    totalB += one[2]
                                    totalA += one[3]
                                }
                            }
                            tile[at] = toByte255(total / SUBSAMPLES)
                            tile[at + 1] = toByte255(totalG / SUBSAMPLES)
                            tile[at + 2] = toByte255(totalB / SUBSAMPLES)
                            tile[at + 3] = toByte255(totalA / SUBSAMPLES)
                        } else {
                            mapPoint(inverse, dx, dy, point)
                            sample(src, point[0], point[1], filter, scratch, one)
                            for (c in 0 until 4) tile[at + c] = toByte255(one[c])
                        }
                    }
                }
                if (!allZero(tile)) out[Tiles.key(tx, ty)] = tile
            }
        }
        return out
    }

    const val MESH_SIDE = 8

    fun meshPoints(keys: Collection<Long>, map: (Double, Double) -> Pt?): Map<Long, DoubleArray>? {
        val n = MESH_SIDE
        val cell = Tiles.SIZE.toDouble() / n
        val out = LinkedHashMap<Long, DoubleArray>()
        for (k in keys) {
            val ox = Tiles.tx(k).toDouble() * Tiles.SIZE
            val oy = Tiles.ty(k).toDouble() * Tiles.SIZE
            val pts = DoubleArray((n + 1) * (n + 1) * 2)
            for (j in 0..n) for (i in 0..n) {
                val q = map(ox + i * cell, oy + j * cell) ?: return null
                if (!q.x.isFinite() || !q.y.isFinite() || abs(q.x) > ADDRESS_LIMIT || abs(q.y) > ADDRESS_LIMIT) return null
                val at = (j * (n + 1) + i) * 2
                pts[at] = q.x; pts[at + 1] = q.y
            }
            out[k] = pts
        }
        return out
    }

    fun warpMesh(src: Map<Long, ByteArray>, map: (Double, Double) -> Pt?): Map<Long, ByteArray> {
        for (entry in src) require(entry.value.size == TILE_BYTES) { "a tile is ${entry.value.size} bytes, not $TILE_BYTES" }
        val keys = src.filterValues { !allZero(it) }.keys
        if (keys.isEmpty()) return emptyMap()
        val mesh = meshPoints(keys, map) ?: return emptyMap()
        var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
        for (pts in mesh.values) for (i in pts.indices step 2) {
            minX = minOf(minX, pts[i]); maxX = maxOf(maxX, pts[i]); minY = minOf(minY, pts[i + 1]); maxY = maxOf(maxY, pts[i + 1])
        }
        if (maxX - minX > MAX_SELECT_SPAN || maxY - minY > MAX_SELECT_SPAN) return emptyMap()
        val n = MESH_SIDE
        val cell = Tiles.SIZE.toDouble() / n
        val out = HashMap<Long, ByteArray>()
        val scratch = ByteArray(16)
        val one = DoubleArray(4)
        val d = DoubleArray(6)
        val sp = DoubleArray(6)
        for ((k, pts) in mesh) {
            val ox = Tiles.tx(k).toDouble() * Tiles.SIZE
            val oy = Tiles.ty(k).toDouble() * Tiles.SIZE
            for (j in 0 until n) for (i in 0 until n) {
                val a = (j * (n + 1) + i) * 2; val b = a + 2; val c = a + (n + 1) * 2 + 2; val e = a + (n + 1) * 2
                val sx0 = ox + i * cell; val sy0 = oy + j * cell; val sx1 = sx0 + cell; val sy1 = sy0 + cell
                // (top-left, top-right, bottom-right) and (top-left, bottom-right, bottom-left)
                d[0] = pts[a]; d[1] = pts[a + 1]; d[2] = pts[b]; d[3] = pts[b + 1]; d[4] = pts[c]; d[5] = pts[c + 1]
                sp[0] = sx0; sp[1] = sy0; sp[2] = sx1; sp[3] = sy0; sp[4] = sx1; sp[5] = sy1
                fillTriangle(src, d, sp, out, scratch, one)
                d[2] = pts[c]; d[3] = pts[c + 1]; d[4] = pts[e]; d[5] = pts[e + 1]
                sp[2] = sx1; sp[3] = sy1; sp[4] = sx0; sp[5] = sy1
                fillTriangle(src, d, sp, out, scratch, one)
            }
        }
        return out.filterValues { !allZero(it) }
    }

    private fun fillTriangle(src: Map<Long, ByteArray>, d: DoubleArray, s: DoubleArray, out: HashMap<Long, ByteArray>,
                             scratch: ByteArray, one: DoubleArray) {
        val area = (d[2] - d[0]) * (d[5] - d[1]) - (d[4] - d[0]) * (d[3] - d[1])
        if (abs(area) < 1e-12) return
        val x0 = floor(minOf(d[0], d[2], d[4]) - 0.5).toInt(); val x1 = floor(maxOf(d[0], d[2], d[4]) - 0.5).toInt() + 1
        val y0 = floor(minOf(d[1], d[3], d[5]) - 0.5).toInt(); val y1 = floor(maxOf(d[1], d[3], d[5]) - 0.5).toInt() + 1
        val eps = 1e-9
        for (py in y0..y1) {
            val cy = py + 0.5
            for (px in x0..x1) {
                val cx = px + 0.5
                // barycentric weights of the pixel centre
                val wa = ((d[2] - cx) * (d[5] - cy) - (d[4] - cx) * (d[3] - cy)) / area
                val wb = ((d[4] - cx) * (d[1] - cy) - (d[0] - cx) * (d[5] - cy)) / area
                val wc = 1.0 - wa - wb
                if (wa < -eps || wb < -eps || wc < -eps) continue
                val sx = wa * s[0] + wb * s[2] + wc * s[4]
                val sy = wa * s[1] + wb * s[3] + wc * s[5]
                sample(src, sx, sy, Filter.BILINEAR, scratch, one)
                val tx = tileOfPx(px); val ty = tileOfPx(py)
                val key = Tiles.key(tx, ty)
                val tile = out[key] ?: run {
                    if (one[3] == 0.0 && one[0] == 0.0 && one[1] == 0.0 && one[2] == 0.0) null
                    else ByteArray(TILE_BYTES).also { out[key] = it }
                } ?: continue
                val at = ((py - ty * Tiles.SIZE) * Tiles.SIZE + (px - tx * Tiles.SIZE)) * 4
                // the most opaque sample wins: a pixel on a shared edge gets the same sample twice, and where the net
                // folds over itself the cells sampling empty margin must not erase the paint (Note 9 run 1202)
                val alpha = toByte255(one[3]).toInt() and 255
                if (alpha <= (tile[at + 3].toInt() and 255) && alpha < 255) continue
                for (ch in 0 until 4) tile[at + ch] = toByte255(one[ch])
            }
        }
    }

    // ── sampling ───────────────────────────────────────────────────────────────────

    private fun mapPoint(h: Homography, x: Double, y: Double, out: DoubleArray) {
        val m = h.m
        val w = m[6] * x + m[7] * y + m[8]
        if (!w.isFinite() || abs(w) < HORIZON_EPS) {
            out[0] = Double.NaN
            out[1] = Double.NaN
            return
        }
        val nx = (m[0] * x + m[1] * y + m[2]) / w
        val ny = (m[3] * x + m[4] * y + m[5]) / w
        out[0] = if (nx.isFinite()) nx else Double.NaN
        out[1] = if (ny.isFinite()) ny else Double.NaN
    }

    private fun sample(
        src: Map<Long, ByteArray>,
        x: Double,
        y: Double,
        filter: Filter,
        scratch: ByteArray,
        out: DoubleArray,
    ) {
        out[0] = 0.0
        out[1] = 0.0
        out[2] = 0.0
        out[3] = 0.0
        if (!x.isFinite() || !y.isFinite()) return
        if (x < ADDRESS_LIMIT_NEG || x > ADDRESS_LIMIT || y < ADDRESS_LIMIT_NEG || y > ADDRESS_LIMIT) return
        if (filter == Filter.NEAREST) {
            val i = floor(x).toInt()
            val j = floor(y).toInt()
            pixelAt(src, i, j, scratch, 0)
            for (c in 0 until 4) out[c] = (scratch[c].toInt() and 0xFF).toDouble()
            return
        }
        val ux = x - 0.5
        val uy = y - 0.5
        val i0 = floor(ux).toInt()
        val j0 = floor(uy).toInt()
        val fx = ux - i0.toDouble()
        val fy = uy - j0.toDouble()
        pixelAt(src, i0, j0, scratch, 0)
        pixelAt(src, i0 + 1, j0, scratch, 4)
        pixelAt(src, i0, j0 + 1, scratch, 8)
        pixelAt(src, i0 + 1, j0 + 1, scratch, 12)
        val w00 = (1.0 - fx) * (1.0 - fy)
        val w10 = fx * (1.0 - fy)
        val w01 = (1.0 - fx) * fy
        val w11 = fx * fy
        for (c in 0 until 4) {
            out[c] = (scratch[c].toInt() and 0xFF) * w00 +
                (scratch[4 + c].toInt() and 0xFF) * w10 +
                (scratch[8 + c].toInt() and 0xFF) * w01 +
                (scratch[12 + c].toInt() and 0xFF) * w11
        }
    }

    private fun pixelAt(src: Map<Long, ByteArray>, x: Int, y: Int, scratch: ByteArray, off: Int) {
        scratch[off] = 0
        scratch[off + 1] = 0
        scratch[off + 2] = 0
        scratch[off + 3] = 0
        val tx = tileOfPx(x)
        val ty = tileOfPx(y)
        val tile = src[Tiles.key(tx, ty)] ?: return
        if (tile.size != TILE_BYTES) return
        val at = ((y - ty * Tiles.SIZE) * Tiles.SIZE + (x - tx * Tiles.SIZE)) * 4
        scratch[off] = tile[at]
        scratch[off + 1] = tile[at + 1]
        scratch[off + 2] = tile[at + 2]
        scratch[off + 3] = tile[at + 3]
    }

    private fun sampleSpan(h: Homography, x: Double, y: Double): Double {
        val m = h.m
        val a0 = m[0]; val a1 = m[1]; val a2 = m[2]
        val b0 = m[3]; val b1 = m[4]; val b2 = m[5]
        val c0 = m[6]; val c1 = m[7]; val c2 = m[8]
        val w = c0 * x + c1 * y + c2
        if (!w.isFinite() || abs(w) < HORIZON_EPS) return 1.0
        val w2 = w * w
        val bigX = a0 * x + a1 * y + a2
        val bigY = b0 * x + b1 * y + b2
        val jxx = (a0 * w - bigX * c0) / w2
        val jxy = (a1 * w - bigX * c1) / w2
        val jyx = (b0 * w - bigY * c0) / w2
        val jyy = (b1 * w - bigY * c1) / w2
        if (!jxx.isFinite() || !jxy.isFinite() || !jyx.isFinite() || !jyy.isFinite()) return 1.0
        val s = jxx * jxx + jxy * jxy + jyx * jyx + jyy * jyy
        val determinant = jxx * jyy - jxy * jyx
        val raw = s * s - 4.0 * determinant * determinant
        // Zero for every uniform scale and slightly negative only for rounding, so it is clamped.
        val discriminant = if (raw > 0.0) raw else 0.0
        val span = sqrt((s + sqrt(discriminant)) / 2.0)
        if (!span.isFinite()) return 1.0
        return span
    }

    private fun toByte255(v: Double): Byte {
        val rounded = (v + 0.5).toInt()
        val clamped = if (rounded < 0) 0 else if (rounded > 255) 255 else rounded
        return clamped.toByte()
    }

    private fun allZero(tile: ByteArray): Boolean {
        for (b in tile) if (b.toInt() != 0) return false
        return true
    }

    // ── constants ──────────────────────────────────────────────────────────────────

    private const val TILE_BYTES = Tiles.SIZE * Tiles.SIZE * 4

    private const val PIXELS_PER_TILE = Tiles.SIZE * Tiles.SIZE

    private const val MINIFY_SIGMA = 2.0

    private const val SUBSAMPLES = 9

    private const val HORIZON_EPS = 1e-9

    private val SUBSAMPLE_OFFSETS: DoubleArray = doubleArrayOf(-1.0 / 3.0, 0.0, 1.0 / 3.0)

    private val CORNER_UNITS: Array<Pt> = arrayOf(
        Pt(0.0, 0.0), Pt(1.0, 0.0), Pt(1.0, 1.0), Pt(0.0, 1.0),
    )

    private const val ADDRESS_LIMIT = 1.0e9
    private const val ADDRESS_LIMIT_NEG = -1.0e9
}
