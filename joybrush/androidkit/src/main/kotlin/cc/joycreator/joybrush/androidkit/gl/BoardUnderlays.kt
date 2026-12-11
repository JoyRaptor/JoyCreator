package cc.joycreator.joybrush.androidkit.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import cc.joycreator.joybrush.core.doc.RectPx

/**
 * DOC-1h: pictures drawn on the paper, under every layer, each filling one board's rectangle: a document board's page.
 * Paint goes over them as it goes over the paper; they are not part of any layer, so they never enter the tiles, the
 * history or the saved pixels (the page is the board's document, kept as words).
 *
 * [set] is called on the GL thread (JbCanvasView.setBoardUnderlay): the bitmap is uploaded at once and may be reused by
 * the caller after the call. [draw] runs right after the paper, with the same view matrix. GL thread only.
 */
internal class BoardUnderlays {
    private class Entry(var rect: RectPx, var texture: Int, var w: Int, var h: Int)

    private val entries = LinkedHashMap<String, Entry>()
    private var program: GlProgram? = null

    val isEmpty: Boolean get() = entries.isEmpty()

    /** Shows [picture] stretched over [rect] (document px) for board [id]; a null [rect] or [picture] takes it away. */
    fun set(id: String, rect: RectPx?, picture: Bitmap?) {
        if (rect == null || picture == null || picture.isRecycled) { remove(id); return }
        val e = entries[id]
        if (e != null && e.w == picture.width && e.h == picture.height) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, e.texture)
            GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, picture)
            e.rect = rect
            return
        }
        if (e != null) GLES30.glDeleteTextures(1, intArrayOf(e.texture), 0)
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, picture, 0)
        entries[id] = Entry(rect, ids[0], picture.width, picture.height)
    }

    /** Takes away every board's picture but those in [keep]. */
    fun retain(keep: Set<String>) { entries.keys.filter { it !in keep }.forEach { remove(it) } }

    /** Draws every picture into [target] through the document-to-clip matrix [m] (column-major 3x3, as the tiles use). */
    fun draw(m: FloatArray, vao: Int, target: Int) {
        if (entries.isEmpty()) return
        val prog = program ?: GlProgram(VERT, FRAG, "board underlay").also { program = it }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        prog.use()
        GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, m, 0)
        GLES30.glUniform1i(prog.loc("u_picture"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindVertexArray(vao)
        for (e in entries.values) {
            GLES30.glUniform4f(prog.loc("u_rect"), e.rect.x.toFloat(), e.rect.y.toFloat(), e.rect.w.toFloat(), e.rect.h.toFloat())
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, e.texture)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES30.glBindVertexArray(0)
    }

    /** The context is gone: its names are dead, forget them without deleting. */
    fun forget() { entries.clear(); program = null }

    fun release() {
        entries.values.forEach { GLES30.glDeleteTextures(1, intArrayOf(it.texture), 0) }
        entries.clear()
        program?.release(); program = null
    }

    private fun remove(id: String) {
        entries.remove(id)?.let { GLES30.glDeleteTextures(1, intArrayOf(it.texture), 0) }
    }

    private companion object {
        // The tile quad (a_corner01 0..1) stretched over the board's rectangle in document px.
        const val VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec2 a_corner01;
uniform vec4 u_rect;
uniform mat3 u_docToClip;
out vec2 v_uv;
void main() {
    vec2 doc = u_rect.xy + a_corner01 * u_rect.zw;
    vec3 c = u_docToClip * vec3(doc, 1.0);
    gl_Position = vec4(c.xy, 0.0, 1.0);
    v_uv = a_corner01;
}
"""
        // Android bitmaps upload premultiplied; the page is opaque, but a look with see-through paper would still blend right.
        const val FRAG = """#version 300 es
precision mediump float;
uniform sampler2D u_picture;
in vec2 v_uv;
out vec4 o_color;
void main() { o_color = texture(u_picture, v_uv); }
"""
    }
}
