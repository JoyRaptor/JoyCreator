package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import android.opengl.GLES31
import cc.joycreator.joybrush.androidkit.gl.GlProgram
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import cc.joycreator.joybrush.core.media.MediaAtlasDraw

/**
 * MED-c (12-23): the GPU side of a blade's steps painted many at a time (jb_paste_blade.comp): the programs, the work area's
 * buffers and the three moves of a run (load, paint, store back). [MediaLayerEngine.pasteSteps] decides when.
 *
 * Compute needs OpenGL ES 3.1 and a buffer a fragment shader can read, which ES 3.0 phones and some 3.1 ones lack:
 * [usable] is then false and every step goes through the passes, as before. So does a phone whose driver will not
 * build one of the programs: it is said once in the log, never to the painter.
 */
internal class PasteBladeGl(private val shaders: ShaderLibrary) {
    private class Compute(shaders: ShaderLibrary, file: String, defines: List<String>, label: String) {
        val program = GlProgram.compute(shaders.source("media/$file", defines), label)
        private val bank = uniformBankOf(program.id, label)
        fun use(): UniformBank { program.use(); return bank }
    }

    private var load: Compute? = null
    private var paint: Compute? = null
    private var storeCanvas: MediaProgram? = null
    private var storeCells: MediaProgram? = null
    private val made get() = listOf(load, paint, storeCanvas, storeCells).count { it != null }

    /** Null until asked; then whether this phone can paint steps this way. */
    private var able: Boolean? = null
    private var maxBlock = 0

    /** Whether [compileNext] has a program left to build. */
    val hasMore: Boolean get() = able != false && made < 4
    val usable: Boolean get() { while (compileNext()) Unit; return able == true && made == 4 }

    private fun limit(name: Int): Int { val v = IntArray(1); GLES30.glGetIntegerv(name, v, 0); return v[0] }

    private fun askPhone(): Boolean {
        val v = Regex("OpenGL ES (\\d+)\\.(\\d+)").find(GLES30.glGetString(GLES30.GL_VERSION) ?: "")
        val at = v?.let { it.groupValues[1].toInt() * 10 + it.groupValues[2].toInt() } ?: 30
        if (at < 31) return false
        maxBlock = limit(GLES31.GL_MAX_SHADER_STORAGE_BLOCK_SIZE)
        return limit(GLES31.GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS) >= 4 && limit(GLES31.GL_MAX_FRAGMENT_SHADER_STORAGE_BLOCKS) >= 1
    }

    /** Builds the next of the four programs; true while there are more. */
    fun compileNext(): Boolean {
        if (!hasMore) return false
        try {
            if (able == null && !askPhone()) { able = false; return false }
            able = true
            val atlas = listOf("JB_ATLAS", "JB_ATLAS_NBR", "JB_ATLAS_OWN")   // it reads only its own cell: every slot in one draw
            when (made) {
                0 -> load = Compute(shaders, "jb_paste_load.comp", emptyList(), "media paste load")
                1 -> paint = Compute(shaders, "jb_paste_blade.comp",
                    if (limit(GLES31.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS) >= 1024) listOf("JB_PASTE_STEPS", "JB_GROUP_1024") else listOf("JB_PASTE_STEPS"), "media paste blade steps")
                2 -> storeCanvas = MediaProgram(shaders, "media/jb_media_quad.vert", "media/jb_paste_store.frag", "media paste store", atlas, es31 = true)
                else -> storeCells = MediaProgram(shaders, "media/jb_media_screen.vert", "media/jb_paste_store.frag", "media paste store cells", listOf("JB_STORE_CELLS"), es31 = true)
            }
        } catch (x: RuntimeException) {
            android.util.Log.w("JoyBrushMedia", "blade steps one by one on this phone: ${x.message}")
            releasePrograms(); able = false
        }
        return hasMore
    }

    fun releasePrograms() {
        load?.program?.release(); paint?.program?.release(); storeCanvas?.release(); storeCells?.release()
        load = null; paint = null; storeCanvas = null; storeCells = null
    }

    // ---- the work area ----
    private val buffers = IntArray(4)     // canvas, next, paper, steps (the shaders' bindings)
    private val held = LongArray(4)       // their bytes

    /** Room for [bytes] in buffer [i], kept for the next runs; false when the phone has none (the passes draw then). */
    private fun room(i: Int, bytes: Long): Boolean {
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

    /** Makes room for a frame's runs before any is painted: [area] work cells at most, [cells] a step at most. */
    fun roomFor(area: Int, cells: Int): Boolean =
        room(0, area * 32L) && room(1, cells * 32L) && room(2, area * 4L) && room(3, STEPS_BYTES)

    private val stage = java.nio.ByteBuffer.allocateDirect(PasteBatch.MAX_STEPS * PasteBatch.STEP_FLOATS * 4).order(java.nio.ByteOrder.nativeOrder())

    /**
     * Copies the canvas ([p0], [p1], [bake]: atlas textures) under run [r]'s work area into it, a tile's piece at a time.
     * [slotAt]: the first atlas texel of a tile's slot, or null where the tile is not here.
     */
    fun load(r: PasteBatch.Run, p0: Int, p1: Int, bake: Int, slotAt: (Int, Int) -> Pair<Int, Int>?) {
        val u = load!!.use()
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)   // the run before may still be reading the work area back
        for (i in intArrayOf(0, 2)) GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, i, buffers[i])
        u.tex("u_p0", p0); u.tex("u_p1", p1); u.tex("u_paperBake", bake)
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

    /** Paints run [r]'s steps, packed in [steps] ([PasteBatch.pack]) from float [at]; [constants] writes what a stroke
     *  keeps. [b0], [b1]: the edge's lanes before it. [half]: the canvas is half floats. */
    fun paint(r: PasteBatch.Run, steps: FloatArray, at: Int, b0: Int, b1: Int, half: Boolean, constants: (UniformBank) -> Unit) {
        val n = r.to - r.from
        stage.clear(); stage.asFloatBuffer().put(steps, at, n * PasteBatch.STEP_FLOATS); stage.limit(n * PasteBatch.STEP_FLOATS * 4)
        GLES30.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, buffers[3])
        // A buffer of its own for each run's list: the run before may still be reading its one.
        GLES30.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, STEPS_BYTES.toInt(), null, GLES30.GL_DYNAMIC_COPY)
        GLES30.glBufferSubData(GLES31.GL_SHADER_STORAGE_BUFFER, CELLS_BYTES, stage.limit(), stage)
        val u = paint!!.use()
        for (i in 0 until 4) GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, i, buffers[i])
        constants(u)
        u.tex("u_brush0", b0); u.tex("u_brush1", b1); u.f1("u_half", if (half) 1 else 0)
        u.i4("u_work", r.work[0], r.work[1], r.work[2], r.work[3]); u.f1("u_steps", n)
        GLES31.glDispatchCompute(1, 1, 1)
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
    }

    /** The programs that put the work area back; each draw is the caller's (its frame buffer and quad). */
    fun storeCanvas(r: PasteBatch.Run): UniformBank = storeCanvas!!.use().also {
        it.i4("u_work", r.work[0], r.work[1], r.work[2], r.work[3])
        GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, buffers[0])
    }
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
        /** The edge's 32 lanes, two vec4s each, ahead of the steps. */
        const val CELLS_BYTES = 64 * 16
        const val STEPS_BYTES = CELLS_BYTES + PasteBatch.MAX_STEPS * PasteBatch.STEP_FLOATS * 4L
    }
}
