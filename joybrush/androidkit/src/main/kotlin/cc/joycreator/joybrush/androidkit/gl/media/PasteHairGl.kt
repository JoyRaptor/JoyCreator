package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import android.opengl.GLES31
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * MED-f (12-23): the GPU side of a hair brush's steps in compute (jb_paste_hair.comp). Unlike a blade's, each step is jobs of
 * its own, as wide as the graphics chip: a hair step touches tens of thousands of cells, too many for one work group to walk.
 */
internal class PasteHairGl(shaders: ShaderLibrary) : PasteComputeGl(shaders, "hair brush") {
    private var take: Compute? = null
    private var canvas: Compute? = null
    private var canvasHeap: Compute? = null
    private var cells: Compute? = null
    private var back: Compute? = null
    private fun part(vararg defines: String, label: String) = Compute(shaders, "jb_paste_hair.comp", listOf("JB_PASTE_HAIR_STEPS") + defines, "media paste hair $label")
    override val builds = listOf(
        { buildLoad(listOf("JB_LOAD_GROUND")) },
        { take = part("JB_PART_TAKE", label = "take") },
        { canvas = part("JB_PART_CANVAS", label = "canvas") },
        { canvasHeap = part("JB_PART_CANVAS", "JB_PASTE_HEAP", label = "canvas (heap)") },
        { cells = part("JB_PART_CELLS", label = "cells") },
        { back = part("JB_PART_BACK", label = "back") },
        { buildStore() },
        { buildCells("JB_STORE_HAIR") },
    )

    override fun releasePrograms() {
        for (p in listOf(take, canvas, canvasHeap, cells, back)) p?.program?.release()
        take = null; canvas = null; canvasHeap = null; cells = null; back = null
        super.releasePrograms()
    }

    /** Makes room for a frame: [area] work cells at most, [cells] in a step's box at most, [steps] in its list. */
    fun roomFor(area: Int, cells: Int, steps: Int): Boolean =
        room(0, area * 32L) && room(1, cells * 32L) && room(2, area * 8L) && room(3, listBytes(steps))

    private fun listBytes(steps: Int) = CELLS_BYTES + steps * HairBatch.STEP_FLOATS * 4L
    private var stage: ByteBuffer = ByteBuffer.allocateDirect(64 * HairBatch.STEP_FLOATS * 4).order(ByteOrder.nativeOrder())
    private var bank = 0

    /** A frame's [n] steps, packed in [list] ([HairBatch.pack]), and the brush's cells before them, from [b0] and [b1]. */
    fun begin(list: FloatArray, n: Int, b0: Int, b1: Int) {
        val bytes = n * HairBatch.STEP_FLOATS * 4
        if (stage.capacity() < bytes) stage = ByteBuffer.allocateDirect(bytes * 2).order(ByteOrder.nativeOrder())
        stage.clear(); stage.asFloatBuffer().put(list, 0, n * HairBatch.STEP_FLOATS); stage.limit(bytes)
        GLES30.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, buffers[3])
        // A buffer of its own for each frame's list: the frame before may still be reading its one.
        GLES30.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, listBytes(n).toInt(), null, GLES30.GL_DYNAMIC_COPY)
        GLES30.glBufferSubData(GLES31.GL_SHADER_STORAGE_BUFFER, CELLS_BYTES, bytes, stage)
        held(3, listBytes(n))
        GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 3, buffers[3])
        val u = take!!.use(); u.tex("u_brush0", b0); u.tex("u_brush1", b1)
        GLES31.glDispatchCompute(2, 1, 1)
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
        bank = 0
    }

    /** Paints run [r]'s steps; [heap] says which draw the heap, [constants] writes what a stroke keeps. */
    fun paint(r: PasteBatch.Run, list: FloatArray, half: Boolean, heap: (Int) -> Boolean, constants: (UniformBank) -> Unit) {
        for (i in 0 until 4) GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, i, buffers[i])
        val heaps = (r.from until r.to).any(heap); val plain = (r.from until r.to).any { !heap(it) }
        for (p in listOfNotNull(canvas.takeIf { plain }, canvasHeap.takeIf { heaps }, cells, back)) {
            val u = p.use()
            u.i4("u_work", r.work[0], r.work[1], r.work[2], r.work[3])
            if (p !== back) { constants(u); u.f1("u_half", if (half) 1 else 0) }
        }
        for (s in r.from until r.to) {
            val o = s * HairBatch.STEP_FLOATS
            val gx = (list[o + 26].toInt() + 7) / 8; val gy = (list[o + 27].toInt() + 7) / 8
            val c = (if (heap(s)) canvasHeap else canvas)!!.use(); c.f1("u_step", s); c.f1("u_bank", bank)
            GLES31.glDispatchCompute(gx, gy, 1)
            // The brush's side reads the same state as the canvas's: no waiting between the two.
            val b = cells!!.use(); b.f1("u_step", s); b.f1("u_bank", bank)
            GLES31.glDispatchCompute(2, 1, 1)
            GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
            back!!.use().f1("u_step", s)
            GLES31.glDispatchCompute(gx, gy, 1)
            GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
            bank = 1 - bank
        }
    }

    /** [storeCells], from the bank the last step wrote. */
    fun storeBrush(): UniformBank = storeCells().also { it.f1("u_bank", bank) }

    private companion object {
        /** The brush's cells, two banks of 32 x 8, two vec4s each, ahead of the steps. */
        const val CELLS_BYTES = 1024 * 16
    }
}
