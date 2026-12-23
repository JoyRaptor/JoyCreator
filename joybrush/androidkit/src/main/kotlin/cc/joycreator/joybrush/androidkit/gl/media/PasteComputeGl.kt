package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import android.opengl.GLES31
import cc.joycreator.joybrush.androidkit.gl.GlProgram
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import cc.joycreator.joybrush.core.media.MediaAtlasDraw

/**
 * What painting a run of paste steps in compute needs whoever's steps they are ([PasteBladeGl], [PasteHairGl]): the programs,
 * built one at a time in idle moments, the work area's four buffers, the canvas into it and back. [MediaLayerEngine.pasteSteps]
 * decides when.
 *
 * Compute needs OpenGL ES 3.1 and a buffer a fragment shader can read, which ES 3.0 phones and some 3.1 ones lack:
 * [usable] is then false and every step goes through the passes, as before. So does a phone whose driver will not
 * build one of the programs: it is said once in the log, never to the painter.
 */
internal abstract class PasteComputeGl(protected val shaders: ShaderLibrary, private val what: String) {
    protected class Compute(shaders: ShaderLibrary, file: String, defines: List<String>, label: String) {
        val program = GlProgram.compute(shaders.source("media/$file", defines), label)
        private val bank = uniformBankOf(program.id, label)
        fun use(): UniformBank { program.use(); return bank }
    }

    protected var load: Compute? = null
    private var storeCanvas: MediaProgram? = null
    protected var storeCells: MediaProgram? = null
    /** What each program is built with, in order; [compileNext] builds one a call. */
    protected abstract val builds: List<() -> Unit>
    private var made = 0

    protected fun buildLoad(defines: List<String>) { load = Compute(shaders, "jb_paste_load.comp", defines, "media paste load") }
    // The store reads only its own cell: every slot in one draw.
    protected fun buildStore() { storeCanvas = MediaProgram(shaders, "media/jb_media_quad.vert", "media/jb_paste_store.frag", "media paste store", listOf("JB_ATLAS", "JB_ATLAS_NBR", "JB_ATLAS_OWN"), es31 = true) }
    protected fun buildCells(define: String) { storeCells = MediaProgram(shaders, "media/jb_media_screen.vert", "media/jb_paste_store.frag", "media paste store cells", listOf(define), es31 = true) }

    /** Null until asked; then whether this phone can paint steps this way. */
    private var able: Boolean? = null
    private var maxBlock = 0

    /** Whether [compileNext] has a program left to build. */
    val hasMore: Boolean get() = able != false && made < builds.size
    /** Whether every program is built by now; builds none. */
    val ready: Boolean get() = able == true && made == builds.size
    /**
     * A stroke's frame asks: whether every program is built, building what the idle moments did not get to for at most about
     * [STROKE_BUILD_MS] of this frame (one program at least). Until then its steps go through the passes, the same picture. All at
     * once would hold one frame for a second where the phone has no built copies yet; none at all left a whole first stroke on
     * the passes (Note 9 queue 1374: the Scraper at 208 ms a frame instead of 16).
     */
    fun readyForStroke(): Boolean {
        if (ready || able == false) return ready
        val t0 = android.os.SystemClock.uptimeMillis(); val before = made
        while (compileNext()) if (android.os.SystemClock.uptimeMillis() - t0 >= STROKE_BUILD_MS) break
        android.util.Log.i("JoyBrushMedia", "$what programs built at a stroke: ${made - before} in ${android.os.SystemClock.uptimeMillis() - t0} ms, $made of ${builds.size}")
        return ready
    }
    /** Builds what is left and says whether this phone can (a probe's question; a stroke asks [readyForStroke]). */
    val usable: Boolean get() { while (compileNext()) Unit; return ready }

    protected fun limit(name: Int): Int { val v = IntArray(1); GLES30.glGetIntegerv(name, v, 0); return v[0] }

    private fun askPhone(): Boolean {
        val v = Regex("OpenGL ES (\\d+)\\.(\\d+)").find(GLES30.glGetString(GLES30.GL_VERSION) ?: "")
        val at = v?.let { it.groupValues[1].toInt() * 10 + it.groupValues[2].toInt() } ?: 30
        if (at < 31) return false
        maxBlock = limit(GLES31.GL_MAX_SHADER_STORAGE_BLOCK_SIZE)
        return limit(GLES31.GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS) >= 4 && limit(GLES31.GL_MAX_FRAGMENT_SHADER_STORAGE_BLOCKS) >= 1
    }

    /** Builds the next program; true while there are more. */
    fun compileNext(): Boolean {
        if (!hasMore) return false
        try {
            if (able == null && !askPhone()) { able = false; return false }
            able = true
            builds[made]()
            made++
        } catch (x: RuntimeException) {
            android.util.Log.w("JoyBrushMedia", "$what steps one by one on this phone: ${x.message}")
            releasePrograms(); able = false
        }
        return hasMore
    }

    open fun releasePrograms() {
        load?.program?.release(); storeCanvas?.release(); storeCells?.release()
        load = null; storeCanvas = null; storeCells = null; made = 0
    }

    // ---- the work area ----
    protected val buffers = IntArray(4)     // canvas, next, paper, steps (the shaders' bindings)
    private val held = LongArray(4)       // their bytes

    /** Room for [bytes] in buffer [i], kept for the next runs; false when the phone has none (the passes draw then). */
    protected fun room(i: Int, bytes: Long): Boolean {
        if (bytes > maxBlock) return false
        if (buffers[i] == 0) GLES30.glGenBuffers(1, buffers, i)
        GLES30.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, buffers[i])
        if (held[i] >= bytes) return true
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
        GLES30.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, bytes.toInt(), null, GLES30.GL_DYNAMIC_COPY)
        if (GLES30.glGetError() != GLES30.GL_NO_ERROR) { held[i] = 0L; return false }
        held[i] = bytes
        return true
    }

    /** Says buffer [i] was made again at [bytes]. */
    protected fun held(i: Int, bytes: Long) { held[i] = bytes }

    /**
     * Copies the canvas ([p0], [p1], [bake], and [ground] where its build takes it: atlas textures) under run [r]'s work area into it, a tile's piece at a time.
     * [slotAt]: the first atlas texel of a tile's slot, or null where the tile is not here.
     */
    fun load(r: PasteBatch.Run, p0: Int, p1: Int, bake: Int, ground: Int, slotAt: (Int, Int) -> Pair<Int, Int>?) {
        val u = load!!.use()
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)   // the run before may still be reading the work area back
        for (i in intArrayOf(0, 2)) GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, i, buffers[i])
        u.tex("u_p0", p0); u.tex("u_p1", p1); u.tex("u_paperBake", bake); u.tex("u_ground", ground)
        val (x0, y0, w, h) = r.work
        val side = MediaAtlasDraw.SIDE; val shift = MediaAtlasDraw.SHIFT
        for (ty in (y0 shr shift)..((y0 + h - 1) shr shift)) for (tx in (x0 shr shift)..((x0 + w - 1) shr shift)) {
            val ax = maxOf(x0, tx * side); val ay = maxOf(y0, ty * side)
            val bx = minOf(x0 + w, tx * side + side); val by = minOf(y0 + h, ty * side + side)
            val at = slotAt(tx, ty)
            u.i4("u_part", ax - x0, ay - y0, bx - ax, by - ay)
            if (at == null) u.i4("u_from", -1, -1, w, 0) else u.i4("u_from", at.first + ax - tx * side, at.second + ay - ty * side, w, 0)
            GLES31.glDispatchCompute((bx - ax + 7) / 8, (by - ay + 7) / 8, 1)
        }
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
    }

    /** Puts the work area back; the draw is the caller's (its frame buffer and quad). */
    fun storeCanvas(r: PasteBatch.Run): UniformBank = storeCanvas!!.use().also {
        it.i4("u_work", r.work[0], r.work[1], r.work[2], r.work[3])
        GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, buffers[0])
    }
    /** Puts the brush's cells back into their textures, likewise. */
    fun storeCells(): UniformBank = storeCells!!.use().also { GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 3, buffers[3]) }

    fun unbind() {
        for (i in 0 until 4) GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, i, 0)
        GLES30.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, 0)
    }

    /** Gives the work area's memory back (the engine sleeps); it is made again when a blade next paints. */
    fun releaseBuffers() {
        if (buffers.any { it != 0 }) GLES30.glDeleteBuffers(4, buffers, 0)
        buffers.fill(0); held.fill(0L)
    }

    private companion object {
        const val STROKE_BUILD_MS = 50L
    }
}
