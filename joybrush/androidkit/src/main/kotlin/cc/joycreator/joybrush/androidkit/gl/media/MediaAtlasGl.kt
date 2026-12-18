package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import cc.joycreator.joybrush.core.media.DabBatch
import cc.joycreator.joybrush.core.media.MediaAtlasDraw
import cc.joycreator.joybrush.core.media.MediaAtlasPlacement
import cc.joycreator.joybrush.core.paint.Tiles
import java.nio.ByteBuffer
import kotlin.math.ceil
import java.nio.ByteOrder

/**
 * Media Atlas v2, slice B1 (tasks/joybrush/specs/MEDIA_ATLAS_V2_20261016.md): the GL side of drawing the media passes
 * one instance per slot, for a [MediaLayerEngine] whose shaders are built with JB_ATLAS.
 *
 * B1 is the IDENTITY layout: the window's own textures are the atlas, its [nx] × [ny] tiles are its slots in place, so
 * the result is the window engine's, bit for bit (tools/media_atlas_parity_check.js). What this class owns: the page
 * table (R32I, a slot per tile), the per-slot instance buffer, and two VAOs (the unit quad + `a_slot`/`a_clip`, and the
 * dab quad + the 24-float dab-with-slot layout). The instance lists come from the JVM-tested [MediaAtlasDraw]. GL thread.
 * Off by default ([enabled]) until B2 places tiles freely.
 */
internal class MediaAtlasGl(private val nx: Int, private val ny: Int, quadBuf: Int, private val broken: Boolean = false) {
    private val draw = MediaAtlasDraw()
    /**
     * The ZERO slot (2026-10-20): the last one, never a tile's, zero in every texture (the engine clears them all when it
     * makes them, and no pass draws a slot that is not a tile's). A tile that is not here is read there: the quadrant reads
     * of jb_media_atlas.glsl need no "is it here" test, which cost the Note 9's water a third of its time.
     */
    val zeroSlot = nx * ny - 1
    /** B1: the identity table (minus the zero slot). B2 ([setResidency]): whatever the host placed where; −1 = not resident. */
    private var slotOf: (Int, Int) -> Int = MediaAtlasDraw.identity(nx, ny).let { id -> { x: Int, y: Int -> id(x, y).takeIf { it != zeroSlot } ?: -1 } }
    private var grid = intArrayOf(0, 0, nx, ny)
    /** True once a host places tiles freely ([setResidency]): the engine then has no window edge. */
    var free = false; private set
    /** Free placement: tile key -> slot, as last set. */
    var resident: Map<Long, Int> = emptyMap(); private set
    private val upload = FloatUploadBuffer()
    /** OIL-STEP: the last neighbourhood handed out, valid while the table is unchanged ([NeighbourMemo.changed]). */
    private val memo = NeighbourMemo()
    val table: Int
    private val instBuf: Int
    private val nbrBuf: Int
    private val dabBuf: Int
    private val quadVao: Int
    private val dabVao: Int

    init {
        require(nx * ny >= 2) { "an atlas needs a slot and its zero slot" }
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0); table = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, table)
        val cells = ByteBuffer.allocateDirect(nx * ny * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        // [broken] (the device probe's control only): every tile's entry names its right-hand neighbour's slot.
        for (ty in 0 until ny) for (tx in 0 until nx) cells.put(if (broken) slotOf((tx + 1) % nx, ty) else slotOf(tx, ty))
        cells.position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R32I, nx, ny, 0, GLES30.GL_RED_INTEGER, GLES30.GL_INT, cells)
        for ((k, v) in listOf(GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_NEAREST, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_NEAREST,
                GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_CLAMP_TO_EDGE))
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, k, v)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        val bufs = IntArray(3); GLES30.glGenBuffers(3, bufs, 0); instBuf = bufs[0]; dabBuf = bufs[1]; nbrBuf = bufs[2]
        val vaos = IntArray(2); GLES30.glGenVertexArrays(2, vaos, 0); quadVao = vaos[0]; dabVao = vaos[1]
        // Rect passes: the unit quad at 0, per instance the slot (1) and the clip rect (2), 8 floats.
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadBuf)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instBuf)
        for (i in 0 until 2) {
            GLES30.glEnableVertexAttribArray(1 + i); GLES30.glVertexAttribPointer(1 + i, 4, GLES30.GL_FLOAT, false, 32, i * 16)
            GLES30.glVertexAttribDivisor(1 + i, 1)
        }
        // JB_ATLAS_NBR_INST passes (MED-b/c): each instance's 3x3 neighbour slots at 3-7, NBR_INTS ints, enabled only while one draws.
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, nbrBuf)
        for (k in 0 until 5) {
            GLES30.glVertexAttribIPointer(3 + k, 4, GLES30.GL_INT, NBR_INTS * 4, k * 16)
            GLES30.glVertexAttribDivisor(3 + k, 1)
        }
        // Dab passes: the unit quad at 0, the dab's five vec4s (1-5) and its slot (6): 24 floats, 96 bytes.
        GLES30.glBindVertexArray(dabVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadBuf)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dabBuf)
        for (i in 0 until 6) {
            GLES30.glEnableVertexAttribArray(1 + i)
            GLES30.glVertexAttribPointer(1 + i, 4, GLES30.GL_FLOAT, false, MediaAtlasDraw.DAB_FLOATS * 4, i * 16)
            GLES30.glVertexAttribDivisor(1 + i, 1)
        }
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    /** The page-table uniforms for a pass whose target slots are `1 shl shift` (8 full resolution, 7 the bead field). */
    /** Media Atlas v2 B2: the page table becomes [map] (tile key -> slot), uploaded at once; the engine loses its window edge. */
    fun setResidency(map: Map<Long, Int>) {
        val t0 = System.nanoTime()
        try { setResidencyNow(map) } finally {
            // Codex audit round 4, ATLAS-TABLE: what each whole-table definition costs on the CPU (bench report only).
            MediaPhases.timer?.let { it("atlas.tableDef us (count)", (System.nanoTime() - t0) / 1000.0); it("atlas.tableCells (count)", (grid[2] * grid[3]).toDouble()) }
        }
    }

    private fun setResidencyNow(map: Map<Long, Int>) {
        for (s in map.values) require(s in 0 until zeroSlot) { "slot $s is not a tile slot of this atlas" }
        val t = MediaAtlasPlacement.table(map, walls)
        free = true; resident = HashMap(map)
        slotOf = t::slotOf; grid = intArrayOf(t.x, t.y, t.w, t.h)
        memo.changed()
        // Codex audit round 4, ATLAS-TABLE: keeping the texture and staging buffer was measured on the Note 9 (2026-11-23) and
        // left out: every table definition of a full oil page together is about 0.5% of its paste time, and reusing them saved none of it.
        val cells = ByteBuffer.allocateDirect(t.data.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        cells.put(t.data); cells.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, table)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R32I, t.w, t.h, 0, GLES30.GL_RED_INTEGER, GLES30.GL_INT, cells)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    /**
     * A JB_ATLAS_NBR pass's reads (jb_media_atlas.glsl): into [out] ((2r+1)² x 2 ints), the first texel of the slots holding
     * tiles ([tx], [ty]) + (-r..r, -r..r), row by row (r = 2: JB_ATLAS_NBR5, the paste brush), x = -1 where a tile is not here and -2 for a wall when [withWalls] (the
     * water's passes, [wallsOn]): what the page table says of each, so the very texels a table read would (the probe's
     * broken table included).
     */
    fun neighbours(tx: Int, ty: Int, out: IntArray, withWalls: Boolean = false, r: Int = 1) {
        // Codex audit round 4, OIL-STEP: the same question under the same table gets the same answer, copied.
        if (AtlasBench.memo && memo.fill(tx, ty, r, withWalls, out)) return
        var i = 0
        for (dy in -r..r) for (dx in -r..r) {
            val x = tx + dx; val y = ty + dy
            val s = if (broken && !free) { if (x in 0 until nx && y in 0 until ny) slotOf((x + 1) % nx, y) else -1 } else slotOf(x, y)
            when {
                withWalls && Tiles.key(x, y) in walls -> { out[i] = -2; out[i + 1] = -2 }
                s < 0 -> { out[i] = -1; out[i + 1] = -1 }
                else -> { out[i] = (s % nx) shl MediaAtlasDraw.SHIFT; out[i + 1] = (s / nx) shl MediaAtlasDraw.SHIFT }   // slotTexel, no Pair
            }
            i += 2
        }
        memo.remember(tx, ty, r, withWalls, out)
    }

    /** Slot [slot]'s first texel (full resolution). */
    fun slotTexel(slot: Int): Pair<Int, Int> = ((slot % nx) shl MediaAtlasDraw.SHIFT) to ((slot / nx) shl MediaAtlasDraw.SHIFT)

    /** Every resident tile layer-px [rect] touches: its slot, the tile, and the part of [rect] in it (layer px, whole pixels). */
    fun forEachPart(rect: FloatArray, f: (slot: Int, tx: Int, ty: Int, x0: Int, y0: Int, x1: Int, y1: Int) -> Unit) =
        forEachPart(rect, MediaAtlasDraw.SHIFT, f)

    /** [forEachPart] for a target at [shift] (7: half resolution): [rect] and the parts in that target's px. */
    fun forEachPart(rect: FloatArray, shift: Int, f: (slot: Int, tx: Int, ty: Int, x0: Int, y0: Int, x1: Int, y1: Int) -> Unit) {
        val x0 = kotlin.math.floor(rect[0]).toInt(); val y0 = kotlin.math.floor(rect[1]).toInt()
        val x1 = kotlin.math.ceil(rect[2]).toInt(); val y1 = kotlin.math.ceil(rect[3]).toInt()
        if (x1 <= x0 || y1 <= y0) return
        val up = MediaAtlasDraw.SHIFT - shift
        for (key in MediaAtlasPlacement.tiles((x0 shl up).toDouble(), (y0 shl up).toDouble(), (x1 shl up).toDouble(), (y1 shl up).toDouble(), 0)) {
            val tx = Tiles.tx(key); val ty = Tiles.ty(key)
            val slot = slotOf(tx, ty); if (slot < 0) continue
            val s = 1 shl shift
            f(slot, tx, ty, maxOf(x0, tx * s), maxOf(y0, ty * s), minOf(x1, tx * s + s), minOf(y1, ty * s + s))
        }
    }

    /** Clears layer-px [rect] of the slot-shaped target bound to [fbo], slot by slot (a window's scissored clear). */
    fun clearRect(fbo: Int, rect: FloatArray, shift: Int = MediaAtlasDraw.SHIFT) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        val down = MediaAtlasDraw.SHIFT - shift
        forEachPart(rect, shift) { slot, tx, ty, x0, y0, x1, y1 ->
            val (ax, ay) = slotTexel(slot)
            GLES30.glScissor((ax shr down) + x0 - (tx shl shift), (ay shr down) + y0 - (ty shl shift), x1 - x0, y1 - y0)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    /**
     * The look's parts of layer-px [rect], each under its scissor before [f] draws it: [inner] = the part of each tile at
     * least [reach] px in from its edges (none when [reach] < 0), else what is left (up to four strips a tile, or the whole
     * part). Whole pixels, so every pixel of [rect] falls in exactly one part.
     */
    fun forEachLookPart(rect: FloatArray, reach: Int, inner: Boolean, f: (slot: Int, tx: Int, ty: Int) -> Unit) {
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        forEachPart(rect) { slot, tx, ty, x0, y0, x1, y1 ->
            val (ax, ay) = slotTexel(slot)
            val ox = ax - tx * MediaAtlasDraw.SIDE; val oy = ay - ty * MediaAtlasDraw.SIDE
            fun part(px0: Int, py0: Int, px1: Int, py1: Int) {
                if (px1 <= px0 || py1 <= py0) return
                GLES30.glScissor(ox + px0, oy + py0, px1 - px0, py1 - py0); f(slot, tx, ty)
            }
            val s = MediaAtlasDraw.SIDE
            val ix0 = maxOf(x0, tx * s + reach); val iy0 = maxOf(y0, ty * s + reach)
            val ix1 = minOf(x1, tx * s + s - reach); val iy1 = minOf(y1, ty * s + s - reach)
            val hasInner = reach >= 0 && ix1 > ix0 && iy1 > iy0
            when {
                inner -> if (hasInner) part(ix0, iy0, ix1, iy1)
                !hasInner -> part(x0, y0, x1, y1)
                else -> {
                    part(x0, y0, x1, iy0); part(x0, iy1, x1, y1)
                    part(x0, iy0, ix0, iy1); part(ix1, iy0, x1, iy1)
                }
            }
        }
    }

    fun uniforms(u: UniformBank, shift: Int = MediaAtlasDraw.SHIFT) {
        bank = u
        u.itex("u_atlasTable", table)
        u.i4("u_atlasGrid", grid[0], grid[1], grid[2], grid[3])
        u.f1("u_atlasSlotsX", nx)
        u.f1("u_atlasShift", shift)
        u.i4("u_atlasWrap", 0, 0, 0, 0)
        u.i4("u_atlasWalls", if (wallsOn) 1 else 0, 0, 0, 0)
        val (zx, zy) = slotTexel(zeroSlot); zero[0] = zx; zero[1] = zy; u.i2v("u_atlasZero", zero)
        if (clipping) u.tex("u_select", selectTex)
    }
    private val zero = IntArray(2)

    // ---- SEL-i: the paint selection, slot by slot (jb_media_clip.glsl's u_select) ----
    /** R8, the full-resolution atlas's size and slot layout: how much of each layer pixel the selection covers. 0 until a clip. */
    var selectTex = 0; private set
    /** True while the passes draw their JB_CLIP builds and read [selectTex]. */
    var clipping = false; private set
    private var zeros: ByteBuffer? = null

    /** Starts keeping the passes inside the selection; every slot reads "not covered" until [fillSelect] says otherwise. */
    fun startClip() {
        if (selectTex == 0) {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0); selectTex = ids[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, selectTex)
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_R8, nx shl MediaAtlasDraw.SHIFT, ny shl MediaAtlasDraw.SHIFT)
            for ((k, v) in listOf(GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_NEAREST, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_NEAREST,
                    GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_CLAMP_TO_EDGE))
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, k, v)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        }
        clipping = true
        for (slot in 0 until nx * ny) fillSelect(slot, null)
    }

    fun stopClip() { clipping = false }

    /** Slot [slot]'s coverage: [coverage] (a selection tile, row 0 = the tile's top layer row, as the slot) or none at all. */
    fun fillSelect(slot: Int, coverage: ByteArray?) {
        if (selectTex == 0) return
        val side = 1 shl MediaAtlasDraw.SHIFT
        val buf = if (coverage != null) ByteBuffer.allocateDirect(side * side).put(coverage).also { it.position(0) }
            else (zeros ?: ByteBuffer.allocateDirect(side * side).also { zeros = it }).also { it.position(0) }
        val (ax, ay) = slotTexel(slot)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, selectTex)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, ax, ay, side, side, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    /** B3: tiles the current pass leaves alone even though they are resident (a drip's dried tail, out of the water). */
    var skip: Set<Long> = emptySet()

    /** B3 (D2): tiles marked in the page table as out of the water; [wallsOn] = the passes now drawn see them as walls. */
    var walls: Set<Long> = emptySet(); private set
    var wallsOn = false

    /** Marks [w] as walls in the page table (uploaded at once when it changed). */
    fun setWalls(w: Set<Long>) {
        if (w == walls) return
        walls = w.toSet()
        memo.changed()
        if (free) setResidency(resident)
    }

    /** A layer-shaped pass over [rect] (x0, y0, x1, y1 at the pass's resolution): one instance per slot it touches, except [skip]. */
    fun drawRect(rect: FloatArray, shift: Int = MediaAtlasDraw.SHIFT) {
        val table = if (skip.isEmpty()) slotOf else { x: Int, y: Int -> if (Tiles.key(x, y) in skip) -1 else slotOf(x, y) }
        drawMade(draw.rects(rect[0], rect[1], rect[2], rect[3], shift, nx, table), shift)
    }

    /**
     * MED-c (12-10): several rectangles (a knife step's bands) as ONE pass: their slot pieces in one instance list, so the
     * pass binds, uploads, splits and switches to its inside build once, not once a band (Note 9: a knife step cost about
     * 1 ms at any size, most of it this set-up repeated for every band of the shade and of the copy). The same pieces with
     * the same builds: each texel gets what it got band by band (the passes read one texture and write another).
     */
    fun drawRectList(rects: List<FloatArray>, shift: Int = MediaAtlasDraw.SHIFT) {
        val table = if (skip.isEmpty()) slotOf else { x: Int, y: Int -> if (Tiles.key(x, y) in skip) -1 else slotOf(x, y) }
        var n = 0
        for ((i, r) in rects.withIndex()) n = if (i == 0) draw.rects(r[0], r[1], r[2], r[3], shift, nx, table) else draw.appendRects(r[0], r[1], r[2], r[3], shift, nx, table)
        // Never row by row: a band alone never had enough pieces for it, and a flush a row would add render passes.
        drawMade(n, shift, rows = false)
    }

    /** Draws the [n] instances [draw] holds, under a scissor round them (or row by row when they lie far apart and [rows]). */
    private fun drawMade(n: Int, shift: Int, rows: Boolean = true) {
        if (n == 0) return
        // The Note 9's GPU renders in tiles and loads and stores its whole target for each pass that has no scissor: an atlas
        // pass cost in proportion to the ATLAS, not to what it drew (2026-10-20: update, bead and look per pixel about half
        // as much with 4 x 6 slots as with 6 x 6). A scissor round the slots the pass draws bounds that.
        val scissor = !GLES30.glIsEnabled(GLES30.GL_SCISSOR_TEST)
        if (rows && scissor && rowPasses > 0 && n >= ROWS_MIN && scattered(n)) { drawByRows(n, shift); return }
        if (scissor) { scissorRound(n, shift); GLES30.glEnable(GLES30.GL_SCISSOR_TEST) }
        try { drawRects(n, shift) } finally { if (scissor) GLES30.glDisable(GLES30.GL_SCISSOR_TEST) }
    }

    /** True when the box round the pass's [n] instances is over [ROWS_WASTE] times what they cover (slots far apart). */
    private fun scattered(n: Int): Boolean {
        val r = draw.rect
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE; var covered = 0f
        for (i in 0 until n) {
            val o = i * 8
            val dx = r[o] - r[o + 2] * 256f; val dy = r[o + 1] - r[o + 3] * 256f   // shift does not matter for the ratio
            x0 = minOf(x0, dx + r[o + 4]); y0 = minOf(y0, dy + r[o + 5]); x1 = maxOf(x1, dx + r[o + 6]); y1 = maxOf(y1, dy + r[o + 7])
            covered += (r[o + 6] - r[o + 4]) * (r[o + 7] - r[o + 5])
        }
        return (x1 - x0) * (y1 - y0) > ROWS_WASTE * covered
    }

    /**
     * A pass over slots far apart in the atlas, drawn one atlas row at a time, each under a scissor round that row's instances
     * and flushed ([rowPasses] 2), so each row is a render pass of its own: this tiled GPU loads and stores a pass's whole
     * scissored area, and one box round slots scattered over the atlas was 45-90 % of it while the water was in ~18 of 48
     * slots. Measured on the Note 9 (10-21, six wet strokes on one drawing, flat): frames 293-482 ms -> 252-300 ms, update
     * and flux per pixel -25 to -40 %. A scissor per row without the flush (1) did nothing: the driver keeps one pass.
     */
    private fun drawByRows(n: Int, shift: Int) {
        val all = draw.rect.copyOf(n * 8)
        if (rowIndex.size < n) rowIndex = IntArray(n * 2)
        val rows = (0 until n).groupBy { all[it * 8 + 1].toInt() }
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        try {
            for ((_, members) in rows.entries.sortedBy { it.key }) {
                for ((k, i) in members.withIndex()) rowIndex[k] = i
                draw.load(all, rowIndex, members.size)
                scissorRound(members.size, shift)
                drawRects(members.size, shift)
                if (rowPasses == 2) GLES30.glFlush()
            }
        } finally { GLES30.glDisable(GLES30.GL_SCISSOR_TEST) }
    }
    private var rowIndex = IntArray(64)

    /** The scissor round the texels the last [MediaAtlasDraw.rects] write (whole pixels). */
    private fun scissorRound(n: Int, shift: Int) {
        val side = 1 shl shift
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
        val r = draw.rect
        for (i in 0 until n) {
            val o = i * 8
            val dx = r[o] - r[o + 2] * side; val dy = r[o + 1] - r[o + 3] * side
            x0 = minOf(x0, kotlin.math.floor(dx + r[o + 4]).toInt()); y0 = minOf(y0, kotlin.math.floor(dy + r[o + 5]).toInt())
            x1 = maxOf(x1, ceil(dx + r[o + 6]).toInt()); y1 = maxOf(y1, ceil(dy + r[o + 7]).toInt())
        }
        GLES30.glScissor(x0, y0, x1 - x0, y1 - y0)
        scissorPx += ((x1 - x0).toLong() * (y1 - y0)) shl (2 * (MediaAtlasDraw.SHIFT - shift)); scissorPasses++
        if (scissorPasses % 500 == 0L) {
            android.util.Log.i("JoyBrushMediaAtlas", "scissor: the last 500 passes drew under ${100 * scissorPx / (500L * nx * ny * 65536)} % of the atlas on average")
            scissorPx = 0
        }
    }
    /** Measurement: the scissored area of the passes drawn so far, in px (MediaAtlas logs it against the atlas's). */
    var scissorPx = 0L; var scissorPasses = 0L

    private fun drawRects(n: Int, shift: Int) {
        val u = bank
        val own = u?.own
        if (u != null && own != null && (u.has("u_nbrSlot") || u.nbrInst)) { drawSplit(u, own, shift, n); return }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instBuf)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * 32, upload.upload(draw.rect, n * 8), GLES30.GL_STREAM_DRAW)
        GLES30.glBindVertexArray(quadVao)
        if (u != null && u.nbrInst) { drawInst(draw.rect, n); return }
        if (u == null || !u.has("u_nbrSlot")) { GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, n); return }
        // JB_ATLAS_NBR: one slot a draw, each handed its 3x3 neighbours (the instance's attributes moved to it).
        for (i in 0 until n) {
            val tx = draw.rect[i * 8 + 2].toInt(); val ty = draw.rect[i * 8 + 3].toInt()
            neighbours(tx, ty, nbrSlots, wallsOn)
            nbrTile[0] = tx; nbrTile[1] = ty; u.i2v("u_nbrTile", nbrTile); u.i2v("u_nbrSlot", nbrSlots)
            for (k in 0 until 2) GLES30.glVertexAttribPointer(1 + k, 4, GLES30.GL_FLOAT, false, 32, i * 32 + k * 16)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, 1)
        }
        for (k in 0 until 2) GLES30.glVertexAttribPointer(1 + k, 4, GLES30.GL_FLOAT, false, 32, k * 16)
    }
    /**
     * MED-b/c (12-18): a JB_ATLAS_NBR_INST pass's [n] instances (already in [instBuf], [quadVao] bound) in ONE draw, each with
     * its tile's 3x3 neighbour slots as attributes 3-7: the very [neighbours] the uniform build was handed a draw at a time,
     * so the same texels are read (the device atlas probe: 0 px against the window). A 512 px oil step was 58 draws (a tile
     * edge strip each, plus the OWN build's) and a knife step 2-3 with a program switch; now one, with one program.
     */
    private fun drawInst(r: FloatArray, n: Int) {
        if (nbrInts.size < n * NBR_INTS) nbrInts = IntArray(maxOf(n, 2 * nbrInts.size / NBR_INTS) * NBR_INTS)
        for (i in 0 until n) {
            neighbours(r[i * 8 + 2].toInt(), r[i * 8 + 3].toInt(), nbrSlots, wallsOn)
            nbrSlots.copyInto(nbrInts, i * NBR_INTS)
            nbrInts[i * NBR_INTS + 18] = 0; nbrInts[i * NBR_INTS + 19] = 0
        }
        if (nbrStage.capacity() < n * NBR_INTS * 4) nbrStage = ByteBuffer.allocateDirect(nbrInts.size * 4).order(ByteOrder.nativeOrder())
        nbrStage.clear()
        nbrStage.asIntBuffer().put(nbrInts, 0, n * NBR_INTS)
        nbrStage.limit(n * NBR_INTS * 4)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, nbrBuf)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * NBR_INTS * 4, nbrStage, GLES30.GL_STREAM_DRAW)
        for (k in 0 until 5) GLES30.glEnableVertexAttribArray(3 + k)
        try { GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, n) }
        finally {
            for (k in 0 until 5) GLES30.glDisableVertexAttribArray(3 + k)
            // The pieces' own buffer again: drawSplit's inner parts upload into it next.
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instBuf)
        }
    }
    /** Pass px the [ni] inner parts of the last [MediaAtlasDraw.split] cover. */
    private fun innerPx(ni: Int): Float {
        val r = draw.inner
        var a = 0f
        for (i in 0 until ni) a += (r[i * 8 + 6] - r[i * 8 + 4]) * (r[i * 8 + 7] - r[i * 8 + 5])
        return a
    }
    private var nbrInts = IntArray(NBR_INTS * 16)
    private var nbrStage: ByteBuffer = ByteBuffer.allocateDirect(NBR_INTS * 16 * 4).order(ByteOrder.nativeOrder())

    /** Layer scale above 1 stretches every read (o = 8 · u_layerScale ...): the reach of an OWN part grows with it. */
    var readScale = 1f

    /**
     * The quadrant build costs the Note 9 about twice the window's per read (the address: subtracts, compares, selects), and
     * a branch per read is worse (MEDIA_ATLAS_FLUX_COST_20261020.md). So the part of each slot at least the pass's reach in
     * from the tile's edges, where no read can leave the tile, is drawn with the pass's OWN build (one draw for all of
     * them), and only the strips along the edges with the quadrant build, slot by slot. Every pixel is drawn once, by a
     * build reading the same texels: the same result, bit for bit (MediaAtlasProbe on the device).
     */
    private fun drawSplit(u: UniformBank, own: MediaProgram, shift: Int, n: Int) {
        draw.split(ceil(u.ownReach * readScale / (1 shl (MediaAtlasDraw.SHIFT - shift))).toInt(), shift)
        val nb = draw.borderCount; val ni = draw.innerCount
        val border = draw.border
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instBuf)
        if (u.nbrInst) {
            // MED-b/c: a pass whose insides are small (a knife step) draws every piece with the instance build, one draw, no
            // switch; a big one (512 px oil) keeps the OWN build for the insides (the quadrant address costs there: Note 9,
            // all in one draw was 3-9 % slower a step) and draws all its edge strips in one draw.
            if (innerPx(ni) < INST_SPLIT_MIN_PX) {
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * 32, upload.upload(draw.rect, n * 8), GLES30.GL_STREAM_DRAW)
                drawInst(draw.rect, n)
                return
            }
            if (nb > 0) {
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, nb * 32, upload.upload(border, nb * 8), GLES30.GL_STREAM_DRAW)
                drawInst(border, nb)
            }
        } else if (nb > 0) {
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, nb * 32, upload.upload(border, nb * 8), GLES30.GL_STREAM_DRAW)
            for (i in 0 until nb) {
                val tx = border[i * 8 + 2].toInt(); val ty = border[i * 8 + 3].toInt()
                neighbours(tx, ty, nbrSlots, wallsOn)
                nbrTile[0] = tx; nbrTile[1] = ty; u.i2v("u_nbrTile", nbrTile); u.i2v("u_nbrSlot", nbrSlots)
                for (k in 0 until 2) GLES30.glVertexAttribPointer(1 + k, 4, GLES30.GL_FLOAT, false, 32, i * 32 + k * 16)
                GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, 1)
            }
            for (k in 0 until 2) GLES30.glVertexAttribPointer(1 + k, 4, GLES30.GL_FLOAT, false, 32, k * 16)
        }
        if (ni > 0) {
            val ou = own.use()
            u.copyInto(ou)
            val inner = draw.inner
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, ni * 32, upload.upload(inner, ni * 8), GLES30.GL_STREAM_DRAW)
            if (!ou.has("u_nbrSlot")) GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, ni)
            else {
                // The NEAR build: its far reads still need the tile's neighbours, slot by slot.
                for (i in 0 until ni) {
                    val tx = inner[i * 8 + 2].toInt(); val ty = inner[i * 8 + 3].toInt()
                    neighbours(tx, ty, nbrSlots, wallsOn)
                    nbrTile[0] = tx; nbrTile[1] = ty; ou.i2v("u_nbrTile", nbrTile); ou.i2v("u_nbrSlot", nbrSlots)
                    for (k in 0 until 2) GLES30.glVertexAttribPointer(1 + k, 4, GLES30.GL_FLOAT, false, 32, i * 32 + k * 16)
                    GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, 1)
                }
                for (k in 0 until 2) GLES30.glVertexAttribPointer(1 + k, 4, GLES30.GL_FLOAT, false, 32, k * 16)
            }
            u.self!!.use()
            u.rebindTextures()
        }
    }
    private val nbrSlots = IntArray(18)
    private val nbrTile = IntArray(2)
    /** The bank of the program the pass made current ([uniforms] is called for every pass before it draws). */
    private var bank: UniformBank? = null

    /**
     * [batch]'s dabs, each once per slot its box touches (dab order kept). [boxOf] writes dab i's layer-px box into its array;
     * it may be generous: a copy outside its slot draws nothing (jb_outsideSlot).
     */
    fun drawDabs(batch: DabBatch, boxOf: (FloatArray, Int, FloatArray) -> Unit, shift: Int = MediaAtlasDraw.SHIFT) =
        drawDabs(batch, boxOf, slotOf, shift)

    /**
     * [batch]'s dabs where the window build scissored them to layer-px [clip] (the wet brush input): one draw per slot,
     * each under that slot's own scissor, its dabs in order. One scissor cannot cover slots that lie apart.
     */
    fun drawDabs(batch: DabBatch, boxOf: (FloatArray, Int, FloatArray) -> Unit, clip: FloatArray, shift: Int = MediaAtlasDraw.SHIFT) {
        val down = MediaAtlasDraw.SHIFT - shift
        forEachPart(clip, shift) { slot, tx, ty, x0, y0, x1, y1 ->
            val (ax, ay) = slotTexel(slot)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            GLES30.glScissor((ax shr down) + x0 - (tx shl shift), (ay shr down) + y0 - (ty shl shift), x1 - x0, y1 - y0)
            drawDabs(batch, boxOf, { x, y -> if (x == tx && y == ty) slot else -1 }, shift)
        }
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    private fun drawDabs(batch: DabBatch, boxOf: (FloatArray, Int, FloatArray) -> Unit, table: (Int, Int) -> Int, shift: Int) {
        val n = draw.dabs(batch.dabs, batch.count, nx, shift, table) { i, out -> boxOf(batch.dabs, i, out) }
        if (n == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dabBuf)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * MediaAtlasDraw.DAB_FLOATS * 4, upload.upload(draw.dabs, n * MediaAtlasDraw.DAB_FLOATS), GLES30.GL_STREAM_DRAW)
        GLES30.glBindVertexArray(dabVao)
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, n)
    }

    fun release() {
        GLES30.glDeleteTextures(1, intArrayOf(table), 0)
        if (selectTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(selectTex), 0); selectTex = 0; clipping = false }
        GLES30.glDeleteBuffers(3, intArrayOf(instBuf, dabBuf, nbrBuf), 0)
        GLES30.glDeleteVertexArrays(2, intArrayOf(quadVao, dabVao), 0)
        upload.reset()
    }

    companion object {
        /** 0 = one scissor round every slot a pass draws; 1 = a scissor per atlas row (no gain); 2 = and a flush after each. */
        @Volatile @JvmStatic var rowPasses = 2
        /** Ints an instance's neighbours take in [nbrBuf]: 9 slots x 2, padded to 5 ivec4. */
        const val NBR_INTS = 20
        /** Inside px below which an instance-build pass draws everything in one draw (knives) rather than split (big oil). */
        const val INST_SPLIT_MIN_PX = 65536f
        /** Fewer instances than this: one pass (a flush costs more than a small pass loses). */
        private const val ROWS_MIN = 4
        /** Draw by rows when the box round the instances is over this many times what they cover. */
        private const val ROWS_WASTE = 1.4f
        /** New media engines draw through the atlas (identity layout). Off until B2; the debug bench may turn it on for an A/B. */
        @Volatile var enabled = false
    }
}
