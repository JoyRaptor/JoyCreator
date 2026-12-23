package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import android.opengl.GLES31
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary

/**
 * MED-c (12-23): the GPU side of a blade's steps painted many at a time (jb_paste_blade.comp): a whole run is one dispatch.
 */
internal class PasteBladeGl(shaders: ShaderLibrary) : PasteComputeGl(shaders, "blade") {
    private var paint: Compute? = null
    // MED-f: the same steps as jobs of their own ([paintWide]).
    private var take: Compute? = null
    private var canvas: Compute? = null
    private var lanes: Compute? = null
    private var back: Compute? = null
    private fun part(define: String) = Compute(shaders, "jb_paste_blade.comp", listOf("JB_PASTE_STEPS", define), "media paste blade ${define.lowercase()}")
    private var bank = 0
    override val builds = listOf(
        { buildLoad(emptyList()) },
        { buildStore() },
        { buildCells("JB_STORE_CELLS") },
        { take = part("JB_PART_TAKE") },
        { canvas = part("JB_PART_CANVAS") },
        { lanes = part("JB_PART_LANES") },
        { back = part("JB_PART_BACK") },
    )

    override fun releasePrograms() { for (p in listOf(paint, take, canvas, lanes, back)) p?.program?.release(); paint = null; take = null; canvas = null; lanes = null; back = null; super.releasePrograms() }

    /** Makes room for a frame's runs before any is painted: [area] work cells at most, [cells] a step at most. */
    fun roomFor(area: Int, cells: Int): Boolean =
        room(0, area * 32L) && room(1, cells * 32L) && room(2, area * 4L) && room(3, STEPS_BYTES)

    private val stage = java.nio.ByteBuffer.allocateDirect(PasteBatch.MAX_STEPS * PasteBatch.STEP_FLOATS * 4).order(java.nio.ByteOrder.nativeOrder())

    /** Paints run [r]'s steps, packed in [steps] ([PasteBatch.pack]) from float [at]; [constants] writes what a stroke
     *  keeps. [b0], [b1]: the edge's lanes before it. [half]: the canvas is half floats. */
    fun paint(r: PasteBatch.Run, steps: FloatArray, at: Int, b0: Int, b1: Int, half: Boolean, constants: (UniformBank) -> Unit) {
        val n = upload(r, steps, at)
        bank = 0
        // The way before [paintWide], kept for comparing the two: built when a bench first asks for it, never ahead.
        val u = (paint ?: Compute(shaders, "jb_paste_blade.comp",
            if (limit(GLES31.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS) >= 1024) listOf("JB_PASTE_STEPS", "JB_GROUP_1024") else listOf("JB_PASTE_STEPS"), "media paste blade steps").also { paint = it }).use()
        constants(u)
        u.tex("u_brush0", b0); u.tex("u_brush1", b1); u.f1("u_half", if (half) 1 else 0)
        u.i4("u_work", r.work[0], r.work[1], r.work[2], r.work[3]); u.f1("u_steps", n)
        GLES31.glDispatchCompute(1, 1, 1)
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
    }

    /** [paint], each step jobs of its own over the whole chip: three small dispatches where [paint] has one work group walk them all. */
    fun paintWide(r: PasteBatch.Run, steps: FloatArray, at: Int, b0: Int, b1: Int, half: Boolean, constants: (UniformBank) -> Unit) {
        val n = upload(r, steps, at)
        bank = 0
        val t = take!!.use(); t.tex("u_brush0", b0); t.tex("u_brush1", b1)
        GLES31.glDispatchCompute(1, 1, 1)
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
        for (p in listOf(canvas!!, lanes!!, back!!)) {
            val u = p.use(); constants(u); u.f1("u_half", if (half) 1 else 0)
            u.i4("u_work", r.work[0], r.work[1], r.work[2], r.work[3])
        }
        for (s in 0 until n) {
            val groups = (steps[at + s * PasteBatch.STEP_FLOATS + 23].toInt() + 63) / 64
            val c = canvas!!.use(); c.f1("u_step", s); c.f1("u_bank", bank)
            GLES31.glDispatchCompute(groups, 1, 1)
            // The blade's side reads the same state as the canvas's: no waiting between the two.
            val l = lanes!!.use(); l.f1("u_step", s); l.f1("u_bank", bank)
            GLES31.glDispatchCompute(1, 1, 1)
            GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
            back!!.use().f1("u_step", s)
            GLES31.glDispatchCompute(groups, 1, 1)
            GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
            bank = 1 - bank
        }
    }

    /** [storeCells], from the bank the last step wrote. */
    fun storeLanes(): UniformBank = storeCells().also { it.f1("u_bank", bank) }

    /** Run [r]'s steps into their buffer, every buffer bound; how many. */
    private fun upload(r: PasteBatch.Run, steps: FloatArray, at: Int): Int {
        val n = r.to - r.from
        stage.clear(); stage.asFloatBuffer().put(steps, at, n * PasteBatch.STEP_FLOATS); stage.limit(n * PasteBatch.STEP_FLOATS * 4)
        GLES30.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, buffers[3])
        // A buffer of its own for each run's list: the run before may still be reading its one.
        GLES30.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, STEPS_BYTES.toInt(), null, GLES30.GL_DYNAMIC_COPY)
        GLES30.glBufferSubData(GLES31.GL_SHADER_STORAGE_BUFFER, CELLS_BYTES, stage.limit(), stage)
        for (i in 0 until 4) GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, i, buffers[i])
        return n
    }

    private companion object {
        /** The edge's 32 lanes, two vec4s each, in two banks, ahead of the steps. */
        const val CELLS_BYTES = 128 * 16
        const val STEPS_BYTES = CELLS_BYTES + PasteBatch.MAX_STEPS * PasteBatch.STEP_FLOATS * 4L
    }
}
