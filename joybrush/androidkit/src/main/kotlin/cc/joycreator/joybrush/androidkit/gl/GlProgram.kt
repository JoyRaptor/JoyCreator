package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import android.opengl.EGL14
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A compiled and linked shader program with cached uniform locations. GL thread only. */
class GlProgram private constructor(val id: Int) {

    constructor(vertexSrc: String, fragmentSrc: String, label: String) :
        this(GlProgramConstruction.build(vertexSrc, fragmentSrc, label, GlesProgramDriver()))

    private val uniforms = HashMap<String, Int>()

    fun use() = GLES30.glUseProgram(id)

    fun loc(name: String): Int = uniforms.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    fun release() = GLES30.glDeleteProgram(id)

    companion object {
        /** A compute program (OpenGL ES 3.1): the caller checks the phone has it. */
        fun compute(src: String, label: String) = GlProgram(GlProgramConstruction.buildCompute(src, label, GlesProgramDriver()))
    }

}

private class GlesProgramDriver : GlProgramDriver {
    private val context = EGL14.eglGetCurrentContext()
    private val status = IntArray(1)
    override fun current() = context != EGL14.EGL_NO_CONTEXT && EGL14.eglGetCurrentContext() == context
    override fun createShader(type: Int) = GLES30.glCreateShader(type)
    override fun compile(shader: Int, source: String) {
        GLES30.glShaderSource(shader, source); GLES30.glCompileShader(shader)
    }
    override fun shaderCompiled(shader: Int): Boolean {
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0); return status[0] != 0
    }
    override fun shaderLog(shader: Int): String = GLES30.glGetShaderInfoLog(shader)
    override fun createProgram() = GLES30.glCreateProgram()
    override fun attach(program: Int, shader: Int) = GLES30.glAttachShader(program, shader)
    override fun link(program: Int) = GLES30.glLinkProgram(program)
    override fun linked(program: Int): Boolean {
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0); return status[0] != 0
    }
    override fun programLog(program: Int): String = GLES30.glGetProgramInfoLog(program)
    override fun deleteShader(shader: Int) = GLES30.glDeleteShader(shader)
    override fun deleteProgram(program: Int) = GLES30.glDeleteProgram(program)

    override fun binaryIdentity(): String? {
        GLES30.glGetIntegerv(GLES30.GL_NUM_PROGRAM_BINARY_FORMATS, status, 0)
        if (status[0] <= 0) return null
        return listOf(GLES30.GL_VENDOR, GLES30.GL_RENDERER, GLES30.GL_VERSION).joinToString("|") { GLES30.glGetString(it) ?: "" } +
            "|" + android.os.Build.FINGERPRINT
    }
    override fun hintRetrievable(program: Int) =
        GLES30.glProgramParameteri(program, GLES30.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GLES30.GL_TRUE)
    override fun loadBinary(program: Int, binary: GlProgramBinary) {
        val buf = ByteBuffer.allocateDirect(binary.bytes.size).order(ByteOrder.nativeOrder())
        buf.put(binary.bytes).position(0)
        GLES30.glProgramBinary(program, binary.format, buf, binary.bytes.size)
        drainErrors() // a refused binary leaves an error; linked() then reads false and the program is compiled
    }
    override fun binaryOf(program: Int): GlProgramBinary? {
        GLES30.glGetProgramiv(program, GLES30.GL_PROGRAM_BINARY_LENGTH, status, 0)
        val n = status[0]
        if (n <= 0) return null
        val out = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
        val len = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer()
        val format = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer()
        GLES30.glGetProgramBinary(program, n, len, format, out)
        if (drainErrors() || len.get(0) <= 0) return null
        return GlProgramBinary(format.get(0), ByteArray(len.get(0)).also { out.position(0); out.get(it) })
    }
    private fun drainErrors(): Boolean {
        var any = false
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) any = true
        return any
    }
}
