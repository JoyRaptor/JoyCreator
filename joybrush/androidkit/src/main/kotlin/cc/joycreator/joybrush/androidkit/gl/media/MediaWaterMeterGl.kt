package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.gl.ShaderLibrary
import cc.joycreator.joybrush.core.media.MediaAtlasDraw
import cc.joycreator.joybrush.core.media.MediaAtlasWaterMeter

/**
 * L2 (B2): the water measurement of tiles that are out of the atlas when it is taken (parked, or in their stores), so the
 * water's rules see every tile they need whatever the atlas's size (core [MediaAtlasWaterMeter]). Each tile's water is
 * copied into a gather texture exactly as it would land in a slot (a park unit 1:1, as [MediaLayerEngine.unparkSlot]; a
 * stored tile as [MediaLayerEngine.loadStoreTile]), then reduced by the atlas's own jb_wet_activity.frag, and read back
 * without waiting, beside the atlas's own reading ([MediaLayerEngine.requestWaterActivity]). GL thread.
 */
internal class MediaWaterMeterGl(private val media: MediaLayerEngine) {
    /** One tile to read: [tex]'s rectangle from ([x], [y]) of [side] texels, [linear] for a stored tile's coarse cells. */
    class Item(val tex: Int, val x: Int, val y: Int, val side: Int, val linear: Boolean)

    private val wf = media.waterCell
    private val cell = MediaAtlasDraw.SIDE / wf
    private var prog: MediaProgram? = null
    private var vao = 0
    private var gather = 0; private var gatherFbo = 0
    private var out = 0; private var outFbo = 0
    private var pbo = 0; private var pboBytes = 0
    private var fence = 0L
    private var count = 0

    /** Starts reading [items]; their readings come back from [take] in this order. */
    fun request(items: List<Item>) {
        cancel()
        if (items.isEmpty()) return
        val p = prog ?: MediaProgram(ShaderLibrary(), "media/jb_media_screen.vert", "media/jb_wet_activity.frag", "media water meter",
            if (wf > 1) listOf("JB_WET_COARSE") else emptyList()).also { prog = it }
        if (vao == 0) { val ids = IntArray(1); GLES30.glGenVertexArrays(1, ids, 0); vao = ids[0] }
        if (gather == 0) {
            gather = MediaTex.full(BATCH * cell, cell); gatherFbo = MediaTex.fbo(gather)
            out = MediaTex.full(BATCH * OUT, OUT); outFbo = MediaTex.fbo(out)
        }
        val batches = (items.size + BATCH - 1) / BATCH
        val bytes = batches * BATCH_BYTES
        if (pbo == 0 || pboBytes < bytes) {
            if (pbo == 0) { val ids = IntArray(1); GLES30.glGenBuffers(1, ids, 0); pbo = ids[0] }
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
            GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, bytes, null, GLES30.GL_STREAM_READ)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            pboBytes = bytes
        }
        val viewport = IntArray(4).also { GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, it, 0) }
        GLES30.glDisable(GLES30.GL_BLEND); GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        for (b in 0 until batches) {
            // A tile with no stored water reads as none, as a slot its stores left empty (MediaLayerEngine.clearSlot).
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, gatherFbo)
            GLES30.glViewport(0, 0, BATCH * cell, cell)
            GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            for (t in 0 until minOf(BATCH, items.size - b * BATCH)) {
                val it = items[b * BATCH + t]
                media.blit(it.tex, it.x, it.y, it.x + it.side, it.y + it.side, gather, t * cell, 0, (t + 1) * cell, cell,
                    if (it.linear) GLES30.GL_LINEAR else GLES30.GL_NEAREST)
            }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, outFbo)
            GLES30.glViewport(0, 0, BATCH * OUT, OUT)
            p.use().tex("u_w0", gather)
            GLES30.glBindVertexArray(vao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            GLES30.glBindVertexArray(0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
            GLES30.glReadPixels(0, 0, BATCH * OUT, OUT, GLES30.GL_RGBA, GLES30.GL_FLOAT, b * BATCH_BYTES)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
        fence =GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
        count = items.size
    }

    /**
     * The readings [request] started: per item, [MediaAtlasWaterMeter.BLOCKS]² blocks of 4 floats, at [offset]. Asked for
     * once the atlas's own reading (started just before it) is in, so it waits for the GPU at most a moment. Null when
     * nothing was asked, or the GPU did not answer.
     */
    fun take(): FloatArray? {
        if (fence == 0L) return null
        val r = GLES30.glClientWaitSync(fence, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 5_000_000_000L)
        GLES30.glDeleteSync(fence); fence = 0L
        if (r != GLES30.GL_ALREADY_SIGNALED && r != GLES30.GL_CONDITION_SATISFIED) return null
        val batches = (count + BATCH - 1) / BATCH
        val n = batches * BATCH_BYTES
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
        val mapped = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, n, GLES30.GL_MAP_READ_BIT) as java.nio.ByteBuffer?
        val a = FloatArray(n / 4)
        mapped?.order(java.nio.ByteOrder.nativeOrder())?.asFloatBuffer()?.get(a)
        GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        return if (mapped == null) null else a
    }

    /** Where block (i, j) of item [item] (j down the tile) lies in what [take] returned. */
    fun offset(item: Int, i: Int, j: Int): Int = (item / BATCH) * (BATCH_BYTES / 4) + (j * BATCH * OUT + (item % BATCH) * OUT + i) * 4

    /** A reading on its way is no longer wanted. */
    fun cancel() { if (fence != 0L) { GLES30.glDeleteSync(fence); fence = 0L } }

    /** The water stopped: its textures go (the program stays for the next stroke). */
    fun drop() {
        cancel()
        if (gather != 0) { MediaTex.deleteFbo(gatherFbo, outFbo); MediaTex.deleteTex(gather, out); gather = 0; gatherFbo = 0; out = 0; outFbo = 0 }
        if (pbo != 0) { GLES30.glDeleteBuffers(1, intArrayOf(pbo), 0); pbo = 0; pboBytes = 0 }
    }

    fun release() {
        drop()
        prog?.release(); prog = null
        if (vao != 0) { GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0); vao = 0 }
    }

    private companion object {
        /** Tiles gathered per draw: 8 slots' water (8 MB of full float at full resolution). */
        const val BATCH = 8
        /** A tile's reading: one texel per 16 px block. */
        const val OUT = MediaAtlasWaterMeter.BLOCKS
        const val BATCH_BYTES = BATCH * OUT * OUT * 16
    }
}
