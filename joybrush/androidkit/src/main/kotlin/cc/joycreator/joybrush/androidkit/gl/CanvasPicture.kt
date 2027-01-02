package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import cc.joycreator.joybrush.core.doc.RectPx
import java.nio.ByteBuffer

/**
 * JB-TIMELAPSE: one small picture of a board, paper and all. [rgba] is premultiplied, its first row the board's top.
 * [step] is the newest undo step it shows; [drawMs] and [fetchMs] are what the drawing thread paid for it.
 */
class CanvasPicture(val board: String?, val rect: RectPx, val w: Int, val h: Int, val rgba: ByteArray, val step: Any?,
                    val drawMs: Float, val fetchMs: Float)

/**
 * JB-TIMELAPSE: a picture leaves the graphics chip without the drawing thread waiting for it. [send] shrinks what is in a
 * framebuffer to half on the chip and asks for its bytes; [take] has them a few frames later. Its target is a renderbuffer, so
 * it owns no texture name. Graphics thread only.
 */
internal class PictureFetch {
    private var fbo = 0
    private var colour = 0
    private var bytes = 0
    private var w = 0
    private var h = 0
    private var fence = 0L

    val waiting: Boolean get() = fence != 0L

    /** The names died with their context. */
    fun forget() { fbo = 0; colour = 0; bytes = 0; w = 0; h = 0; fence = 0L }

    fun release() {
        if (fence != 0L) GLES30.glDeleteSync(fence)
        if (fbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        if (colour != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(colour), 0)
        if (bytes != 0) GLES30.glDeleteBuffers(1, intArrayOf(bytes), 0)
        forget()
    }

    /** What [source] holds at [sw] x [sh], shrunk to [toW] x [toH]. The caller puts the framebuffer bindings back. */
    fun send(source: Int, sw: Int, sh: Int, toW: Int, toH: Int) {
        if (fence != 0L) { GLES30.glDeleteSync(fence); fence = 0L }
        if (toW != w || toH != h) release()
        if (fbo == 0) {
            val n = IntArray(1)
            GLES30.glGenFramebuffers(1, n, 0); fbo = n[0]
            GLES30.glGenRenderbuffers(1, n, 0); colour = n[0]
            GLES30.glGenBuffers(1, n, 0); bytes = n[0]
            w = toW; h = toH
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, colour)
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_RGBA8, w, h)
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, colour)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, bytes)
            GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, w * h * 4, null, GLES30.GL_STREAM_READ)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        }
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, source)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, fbo)
        GLES30.glBlitFramebuffer(0, 0, sw, sh, 0, 0, w, h, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR)
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fbo)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, bytes)
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, 0)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        val e = GLES30.glGetError()
        if (e != GLES30.GL_NO_ERROR) { release(); error("a picture of the page was refused (0x${Integer.toHexString(e)})") }
        fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
        GLES30.glFlush()
    }

    /** The bytes, or null while the chip is still at it. */
    fun take(): ByteArray? {
        if (fence == 0L) return null
        val s = GLES30.glClientWaitSync(fence, 0, 0L)
        if (s == GLES30.GL_TIMEOUT_EXPIRED) return null
        GLES30.glDeleteSync(fence); fence = 0L
        if (s == GLES30.GL_WAIT_FAILED) error("a picture of the page was lost")
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, bytes)
        try {
            val n = w * h * 4
            val at = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, n, GLES30.GL_MAP_READ_BIT) as? ByteBuffer
                ?: error("a picture of the page could not be read")
            val out = ByteArray(n)
            at.get(out)
            GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
            return out
        } finally { GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0) }
    }
}
