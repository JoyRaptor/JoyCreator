package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import cc.joycreator.joybrush.core.paint.Tiles

/** What the canvas asks of a liquify stroke (EVD-h): the mode (Liquify.modeCode) and the strength 0..1. */
class LiquifyParams(val mode: Int, val amount: Float)

/**
 * EVD-h: a liquify stroke's GPU work, apart from the paint engine's other strokes. GL thread only.
 *
 * Each touched tile keeps a displacement field (RGBA16F, RG = doc px read from behind the pixel). A dab is composed into
 * the fields it covers (jb_liquify_dab.frag, D' = d + D(p - d)): every covered tile is drawn into a scratch texture from the
 * fields as they were, then copied back, so no tile reads a neighbour this dab already changed. Then each touched stroke tile
 * is the pen-down layer read through its field (jb_liquify_resample.frag); the commit replaces the layer tile with it.
 *
 * The engine supplies its framebuffer, textures and the pen-down tiles through [Host]; this class owns only the fields, the
 * scratch textures and its two programs. Bend on paint (EVD-g) may write the same fields and reuse [resample].
 */
class LiquifyPass(private val shaders: ShaderLibrary, private val size: Int) {

    interface Host {
        /** The engine's framebuffer, bound for drawing. */
        val fbo: Int
        /** A new size x size RGBA16F texture (linear, clamped). */
        fun newField(): Int
        /** A transparent texture for a cell with nothing in it. */
        val zeroTex: Int
        /** The pen-down layer tile at [key] (or a transparent one). */
        fun penDown(key: Long): Int
        /** The tile -> framebuffer matrix for jb_tile.vert. */
        fun tileToClip(ox: Float, oy: Float): FloatArray
        /** The engine's VAO of one unit quad at attribute 0. */
        val tileVao: Int
    }

    private var dabProg: GlProgram? = null
    private var resampleProg: GlProgram? = null
    private val fields = HashMap<Long, Int>()
    private val scratch = ArrayList<Int>()
    private val free = ArrayList<Int>()
    private var lastX = Float.NaN
    private var lastY = Float.NaN

    /** The tiles whose fields this stroke has touched. */
    val touched: Set<Long> get() = fields.keys

    /** Reads are kept inside the pen-down 3x3 neighbourhood (Liquify.MAX_REACH_TILES). */
    val cap: Float get() = size * cc.joycreator.joybrush.core.brush.Liquify.MAX_REACH_TILES

    fun beginStroke() { lastX = Float.NaN; lastY = Float.NaN }

    /**
     * Composes [dabs] (x, y, radius, flow) into the fields, in order, and returns the tiles they changed. The push step is the
     * distance from the previous dab of the stroke (0 for its first).
     */
    fun dabs(host: Host, params: LiquifyParams, dabs: List<cc.joycreator.joybrush.core.paint.Dab>): Set<Long> {
        val prog = dabProg ?: GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_liquify_dab.frag"), "liquify dab").also { dabProg = it }
        val changed = LinkedHashSet<Long>()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, host.fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(host.tileVao)
        prog.use()
        GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
        GLES30.glUniform1i(prog.loc("u_mode"), params.mode)
        GLES30.glUniform1f(prog.loc("u_cap"), cap)
        val readFbo = IntArray(1)
        GLES30.glGenFramebuffers(1, readFbo, 0)
        try {
            for (d in dabs) {
                val sx = if (lastX.isNaN()) 0f else d.x - lastX
                val sy = if (lastY.isNaN()) 0f else d.y - lastY
                lastX = d.x; lastY = d.y
                val amount = (params.amount * d.flow).coerceIn(0f, 1f)
                if (amount <= 0f || d.radius <= 0f) continue
                if (params.mode == 0 && sx == 0f && sy == 0f) continue
                val keys = keysUnder(d.x, d.y, d.radius)
                for (k in keys) fields.getOrPut(k) { host.newField().also { clear(host, it) } }
                // 1. every covered tile into its scratch, reading the fields as they were before this dab
                while (scratch.size < keys.size) scratch += free.removeLastOrNull() ?: host.newField()
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, host.fbo)
                prog.use()
                GLES30.glUniform4f(prog.loc("u_dab"), d.x, d.y, d.radius, amount)
                GLES30.glUniform2f(prog.loc("u_step"), sx, sy)
                for ((i, k) in keys.withIndex()) {
                    attach(scratch[i])
                    val ox = (Tiles.tx(k) * size).toFloat(); val oy = (Tiles.ty(k) * size).toFloat()
                    GLES30.glUniform2f(prog.loc("u_tileOrigin"), ox, oy)
                    GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, host.tileToClip(ox, oy), 0)
                    bindNeighbours(prog, k) { fields[it] ?: host.zeroTex }
                    scissor(k, d.x, d.y, d.radius)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                }
                // 2. back into the fields, over the dab's rect only
                for ((i, k) in keys.withIndex()) {
                    GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, readFbo[0])
                    GLES30.glFramebufferTexture2D(GLES30.GL_READ_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, scratch[i], 0)
                    GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, host.fbo)
                    attachDraw(fields.getValue(k))
                    val r = rectIn(k, d.x, d.y, d.radius)
                    GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                    GLES30.glBlitFramebuffer(r[0], r[1], r[2], r[3], r[0], r[1], r[2], r[3], GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
                    changed += k
                }
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, host.fbo)
            }
        } finally {
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteFramebuffers(1, readFbo, 0)
            for (i in 0..8) { GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0) }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindVertexArray(0)
        }
        return changed
    }

    /** Each tile of [keys]: [target] (its stroke tile) = the pen-down layer read through its field. */
    fun resample(host: Host, keys: Collection<Long>, target: (Long) -> Int) {
        if (keys.isEmpty()) return
        val prog = resampleProg ?: GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_liquify_resample.frag"), "liquify resample").also { resampleProg = it }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, host.fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBindVertexArray(host.tileVao)
        prog.use()
        GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
        GLES30.glUniform1i(prog.loc("u_field"), 9)
        for (k in keys) {
            val field = fields[k] ?: continue
            attach(target(k))
            val ox = (Tiles.tx(k) * size).toFloat(); val oy = (Tiles.ty(k) * size).toFloat()
            GLES30.glUniform2f(prog.loc("u_tileOrigin"), ox, oy)
            GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, host.tileToClip(ox, oy), 0)
            bindNeighbours(prog, k) { host.penDown(it) }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE9)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, field)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        for (i in 0..9) { GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0) }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindVertexArray(0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /** The stroke ended or was cancelled: the fields and scratch go back to the pool (kept for the next liquify stroke). */
    fun endStroke() {
        free += fields.values; free += scratch
        fields.clear(); scratch.clear()
        while (free.size > POOL) GLES30.glDeleteTextures(1, intArrayOf(free.removeAt(free.lastIndex)), 0)
        lastX = Float.NaN; lastY = Float.NaN
    }

    /** GL context lost or the engine releasing: delete what is held. [alive] false: the names died with the context. */
    fun release(alive: Boolean = true) {
        val all = (fields.values + scratch + free).toIntArray()
        if (alive && all.isNotEmpty()) GLES30.glDeleteTextures(all.size, all, 0)
        if (alive) { dabProg?.release(); resampleProg?.release() }
        fields.clear(); scratch.clear(); free.clear(); dabProg = null; resampleProg = null
    }

    // ---- inside ----

    private fun keysUnder(x: Float, y: Float, r: Float): List<Long> {
        val tx0 = Math.floorDiv(kotlin.math.floor(x - r).toInt(), size); val tx1 = Math.floorDiv(kotlin.math.floor(x + r).toInt(), size)
        val ty0 = Math.floorDiv(kotlin.math.floor(y - r).toInt(), size); val ty1 = Math.floorDiv(kotlin.math.floor(y + r).toInt(), size)
        return buildList { for (ty in ty0..ty1) for (tx in tx0..tx1) add(Tiles.key(tx, ty)) }
    }

    /** The dab's rect inside tile [k], in the tile's own pixels: x0, y0, x1, y1 (exclusive). */
    private fun rectIn(k: Long, x: Float, y: Float, r: Float): IntArray {
        val ox = Tiles.tx(k) * size; val oy = Tiles.ty(k) * size
        return intArrayOf(
            (kotlin.math.floor(x - r).toInt() - ox - 1).coerceIn(0, size), (kotlin.math.floor(y - r).toInt() - oy - 1).coerceIn(0, size),
            (kotlin.math.ceil(x + r).toInt() - ox + 1).coerceIn(0, size), (kotlin.math.ceil(y + r).toInt() - oy + 1).coerceIn(0, size))
    }

    private fun scissor(k: Long, x: Float, y: Float, r: Float) {
        val q = rectIn(k, x, y, r)
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(q[0], q[1], q[2] - q[0], q[3] - q[1])
    }

    private fun bindNeighbours(prog: GlProgram, k: Long, tex: (Long) -> Int) {
        for (dy in -1..1) for (dx in -1..1) {
            val unit = (dy + 1) * 3 + dx + 1
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex(Tiles.key(Tiles.tx(k) + dx, Tiles.ty(k) + dy)))
            GLES30.glUniform1i(prog.loc("u_n${dx + 1}${dy + 1}"), unit)
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun clear(host: Host, tex: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, host.fbo)
        attach(tex)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    private fun attach(tex: Int) =
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)

    private fun attachDraw(tex: Int) =
        GLES30.glFramebufferTexture2D(GLES30.GL_DRAW_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)

    private companion object { const val POOL = 24 }
}
