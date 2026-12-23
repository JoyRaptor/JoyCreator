package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import android.opengl.GLES31
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * MED-c (12-23): what a small paint step costs this graphics chip apart from the paint itself. A Scraper step at 110 px is
 * about a millisecond whatever its size, so this times empty steps: the same two full-float planes read and written in a
 * small box, once as render passes (a frame buffer switch each, as a paste step does) and once as compute work, where no
 * frame buffer is loaded and stored. Debug bench only (`jb_step_cost`); GL thread; it makes and deletes its own objects.
 */
internal object PasteCostProbe {
    private const val SIDE = 1024
    private const val N = 200

    fun measure(): JSONObject {
        val o = JSONObject()
        val vp = IntArray(4); GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, vp, 0)
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
        val tex = IntArray(4) { MediaTex.full(SIDE, SIDE) }
        val small = IntArray(4) { MediaTex.full(32, 8) }
        val fbo = IntArray(2) { MediaTex.fbo(tex[it * 2], tex[it * 2 + 1]) }
        val smallFbo = IntArray(2) { MediaTex.fbo(small[it * 2], small[it * 2 + 1]) }
        val vao = IntArray(1); GLES30.glGenVertexArrays(1, vao, 0)
        val buf = IntArray(2); GLES30.glGenBuffers(2, buf, 0)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(vao[0])
        for (b in buf) {
            GLES30.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, b)
            GLES30.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, 512 * 128 * 32, ByteBuffer.allocateDirect(512 * 128 * 32).order(ByteOrder.nativeOrder()), GLES30.GL_DYNAMIC_COPY)
        }
        val draw = program(GLES30.GL_VERTEX_SHADER to VERT, GLES30.GL_FRAGMENT_SHADER to FRAG)
        fun pass(target: Int, w: Int, h: Int, a: Int, b: Int) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, b)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, a)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST); GLES30.glScissor(0, 0, w, h)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        /** Milliseconds one of [N] costs in all, and how much of that the processor spent handing it over. */
        fun time(name: String, block: (Int) -> Unit) {
            block(0); block(1); GLES30.glFinish()
            val t0 = System.nanoTime()
            for (i in 0 until N) block(i)
            val t1 = System.nanoTime()
            GLES30.glFinish()
            o.put(name, JSONObject().put("ms", (System.nanoTime() - t0) / 1e6 / N).put("handOverMs", (t1 - t0) / 1e6 / N))
        }
        GLES30.glUseProgram(draw)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(draw, "u_a"), 0); GLES30.glUniform1i(GLES30.glGetUniformLocation(draw, "u_b"), 1)
        for ((w, h) in listOf(8 to 8, 128 to 32, 256 to 256, 1024 to 1024)) {
            GLES30.glViewport(0, 0, SIDE, SIDE)
            time("pass ${w}x$h") { i -> pass(fbo[1 - i % 2], w, h, tex[i % 2 * 2], tex[i % 2 * 2 + 1]) }
        }
        time("pass brush cells") { i -> GLES30.glViewport(0, 0, 32, 8); pass(smallFbo[1 - i % 2], 32, 8, small[i % 2 * 2], small[i % 2 * 2 + 1]) }
        time("step: cells, 128x32, back") { i ->
            GLES30.glViewport(0, 0, 32, 8); pass(smallFbo[1 - i % 2], 32, 8, tex[0], tex[1])
            GLES30.glViewport(0, 0, SIDE, SIDE); pass(fbo[1], 128, 32, tex[0], tex[1]); pass(fbo[0], 128, 32, tex[2], tex[3])
        }
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        val limits = JSONObject()
        fun limit(name: String, e: Int) { val v = IntArray(1); GLES30.glGetIntegerv(e, v, 0); limits.put(name, v[0]) }
        limit("invocations", GLES31.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS); limit("sharedBytes", GLES31.GL_MAX_COMPUTE_SHARED_MEMORY_SIZE)
        limit("computeStorage", GLES31.GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS); limit("fragmentStorage", GLES31.GL_MAX_FRAGMENT_SHADER_STORAGE_BLOCKS)
        limit("storageBytes", GLES31.GL_MAX_SHADER_STORAGE_BLOCK_SIZE)
        o.put("limits", limits).put("version", GLES30.glGetString(GLES30.GL_VERSION))
        try {
            // One step a dispatch, a barrier after each, the canvas in a buffer.
            val one = program(GLES31.GL_COMPUTE_SHADER to compute(64, false))
            GLES30.glUseProgram(one)
            for ((w, h) in listOf(128 to 32, 256 to 64)) {
                val count = GLES30.glGetUniformLocation(one, "u_count"); val step = GLES30.glGetUniformLocation(one, "u_step")
                GLES30.glUniform1i(count, w * h)
                time("dispatch ${w}x$h") { i ->
                    GLES30.glUniform1i(step, i)
                    GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, buf[i % 2]); GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 1, buf[1 - i % 2])
                    GLES31.glDispatchCompute((w * h + 63) / 64, 1, 1); GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
                }
            }
            GLES30.glDeleteProgram(one)
            // Many steps in ONE dispatch of one work group, which waits for itself between steps.
            for (size in listOf(256, 1024)) {
                val many = program(GLES31.GL_COMPUTE_SHADER to compute(size, true))
                GLES30.glUseProgram(many)
                val count = GLES30.glGetUniformLocation(many, "u_count"); val steps = GLES30.glGetUniformLocation(many, "u_steps")
                GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, buf[0]); GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 1, buf[1])
                GLES30.glUniform1i(steps, 16)
                for ((w, h) in listOf(128 to 32, 256 to 64)) {
                    GLES30.glUniform1i(count, w * h)
                    time("16 steps in one, group $size, ${w}x$h") { GLES31.glDispatchCompute(1, 1, 1); GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT) }
                }
                GLES30.glDeleteProgram(many)
            }
        } catch (e: RuntimeException) { o.put("computeFailed", e.message) }
        GLES30.glUseProgram(0)
        for (i in 0..1) GLES30.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, i, 0)
        GLES30.glDeleteProgram(draw); GLES30.glDeleteBuffers(2, buf, 0); GLES30.glBindVertexArray(0); GLES30.glDeleteVertexArrays(1, vao, 0)
        MediaTex.deleteFbo(*fbo); MediaTex.deleteFbo(*smallFbo); MediaTex.deleteTex(*tex); MediaTex.deleteTex(*small)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0); GLES30.glViewport(vp[0], vp[1], vp[2], vp[3])
        return o.put("glError", GLES30.glGetError())
    }

    private fun program(vararg stages: Pair<Int, String>): Int {
        val p = GLES30.glCreateProgram(); val ok = IntArray(1)
        for ((type, src) in stages) {
            val s = GLES30.glCreateShader(type); GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "probe shader: ${GLES30.glGetShaderInfoLog(s)}" }
            GLES30.glAttachShader(p, s); GLES30.glDeleteShader(s)
        }
        GLES30.glLinkProgram(p); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "probe link: ${GLES30.glGetProgramInfoLog(p)}" }
        return p
    }

    private const val VERT = "#version 300 es\nvoid main() { gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0); }"
    private const val FRAG = "#version 300 es\nprecision highp float; precision highp int;\nuniform highp sampler2D u_a, u_b;\n" +
        "layout(location = 0) out vec4 o_a; layout(location = 1) out vec4 o_b;\n" +
        "void main() { ivec2 c = ivec2(gl_FragCoord.xy); o_a = texelFetch(u_a, c, 0) + 0.001; o_b = texelFetch(u_b, c, 0); }"

    /** A paint-like step over u_count pixels of two vec4s; [many]: u_steps of them, each waiting for the one before it. */
    private fun compute(size: Int, many: Boolean) = "#version 310 es\nprecision highp float; precision highp int;\n" +
        "layout(local_size_x = $size) in;\n" +
        "layout(std430, binding = 0) ${if (many) "coherent " else ""}buffer A { vec4 a[]; };\nlayout(std430, binding = 1) ${if (many) "coherent " else ""}buffer B { vec4 b[]; };\n" +
        "uniform int u_count; ${if (many) "uniform int u_steps;" else "uniform int u_step;"}\n" +
        "void main() {\n int me = int(gl_GlobalInvocationID.x);\n" +
        (if (many) " for (int s = 0; s < u_steps; s++) {\n" +
            "  for (int i = me; i < u_count; i += $size) { b[2 * i] = a[2 * i] + 0.001 * exp(-float(s)); b[2 * i + 1] = a[2 * i + 1]; }\n" +
            "  memoryBarrierBuffer(); barrier();\n" +
            "  for (int i = me; i < u_count; i += $size) { a[2 * i] = b[2 * i]; a[2 * i + 1] = b[2 * i + 1]; }\n" +
            "  memoryBarrierBuffer(); barrier();\n }\n"
        else " if (me < u_count) { b[2 * me] = a[2 * me] + 0.001 * exp(-float(u_step & 7)); b[2 * me + 1] = a[2 * me + 1]; }\n") + "}\n"
}
