package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import android.opengl.GLES31
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary

/**
 * MED-c (12-23): the GPU side of a blade's steps painted many at a time (jb_paste_blade.comp): a whole run is one dispatch.
 */
internal class PasteBladeGl(shaders: ShaderLibrary) : PasteComputeGl(shaders, "blade") {
    private var paint: Compute? = null
    override val builds = listOf(
        { buildLoad(emptyList()) },
        { paint = Compute(shaders, "jb_paste_blade.comp",
            if (limit(GLES31.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS) >= 1024) listOf("JB_PASTE_STEPS", "JB_GROUP_1024") else listOf("JB_PASTE_STEPS"), "media paste blade steps") },
        { buildStore() },
        { buildCells("JB_STORE_CELLS") },
    )

    override fun releasePrograms() { paint?.program?.release(); paint = null; super.releasePrograms() }

    /** Makes room for a frame's runs before any is painted: [area] work cells at most, [cells] a step at most. */
    fun roomFor(area: Int, cells: Int): Boolean =
        room(0, area * 32L) && room(1, cells * 32L) && room(2, area * 4L) && room(3, STEPS_BYTES)

    private val stage = java.nio.ByteBuffer.allocateDirect(PasteBatch.MAX_STEPS * PasteBatch.STEP_FLOATS * 4).order(java.nio.ByteOrder.nativeOrder())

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

    private companion object {
        /** The edge's 32 lanes, two vec4s each, ahead of the steps. */
        const val CELLS_BYTES = 64 * 16
        const val STEPS_BYTES = CELLS_BYTES + PasteBatch.MAX_STEPS * PasteBatch.STEP_FLOATS * 4L
    }
}
