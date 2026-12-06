package cc.joycreator.avatar.draw;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * The pilot's quiet rings on what a finger can take (hands, feet, pins) in Motion and Perform, drawn on the GPU stage over the
 * character (item 43, lane O): before, a view over the stage drew them, so the character's sway redrew the room's window every
 * frame. Same look as that view: a 1.5 dp line, white at 34% ({@code 0x57FFFFFF}), round the ring's radius, smoothed edges.
 *
 * <p>{@link RingPlace#place} (pure Java, checked on the JVM) turns rings in the character's drawing space into circles on the
 * glass. Call {@link #draw} on the GL thread; {@link #release()} after the surface went away.</p>
 */
public final class RingsGl {
    /** The ring line's colour as the view drew it: white at 0x57 / 255. */
    public static final float ALPHA = 0x57 / 255f;
    /** The line's width in dp. */
    public static final float LINE_DP = 1.5f;

    private static final String VS = "attribute vec2 p; attribute vec3 c; uniform vec2 sz; varying vec2 px; varying vec3 cr;"
            + "void main(){ px = p; cr = c; gl_Position = vec4(p.x/sz.x*2.0-1.0, 1.0-p.y/sz.y*2.0, 0.0, 1.0); }";
    // the line's distance from the circle, smoothed over a pixel; premultiplied white
    private static final String FS = "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n"
            + "uniform float hw; uniform float a; varying vec2 px; varying vec3 cr;"
            + "void main(){ float d = abs(length(px - cr.xy) - cr.z); float k = clamp(hw + 0.5 - d, 0.0, 1.0) * a;"
            + " gl_FragColor = vec4(k, k, k, k); }";

    private int prog, aP, aC, uSz, uHalf, uA;
    private FloatBuffer buf;

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    private void ensure() {
        if (prog != 0) return;
        prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, VS));
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, FS));
        GLES20.glLinkProgram(prog);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) android.util.Log.w("AvatarRoom", "rings program: " + GLES20.glGetProgramInfoLog(prog));
        aP = GLES20.glGetAttribLocation(prog, "p");
        aC = GLES20.glGetAttribLocation(prog, "c");
        uSz = GLES20.glGetUniformLocation(prog, "sz");
        uHalf = GLES20.glGetUniformLocation(prog, "hw");
        uA = GLES20.glGetUniformLocation(prog, "a");
    }

    /** Draws {@code circles} ({@link RingPlace#place}'s {x, y, radius px} triples) over what is on the surface. Leaves the blend on. */
    public void draw(int width, int height, float density, float[] circles) {
        int n = circles == null ? 0 : circles.length / 3;
        if (n == 0) return;
        ensure();
        float line = LINE_DP * density, pad = line + 2;
        int floats = n * 6 * 5;
        if (buf == null || buf.capacity() < floats)
            buf = ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        buf.clear();
        for (int i = 0; i < n; i++) {
            float x = circles[i * 3], y = circles[i * 3 + 1], r = circles[i * 3 + 2], e = r + pad;
            float x0 = x - e, y0 = y - e, x1 = x + e, y1 = y + e;
            float[][] corners = {{x0, y0}, {x1, y0}, {x0, y1}, {x1, y0}, {x1, y1}, {x0, y1}};
            for (float[] k : corners) buf.put(k[0]).put(k[1]).put(x).put(y).put(r);
        }
        buf.position(0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);                 // (client-side vertices, as StageGroundGl)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glUseProgram(prog);
        GLES20.glUniform2f(uSz, width, height);
        GLES20.glUniform1f(uHalf, line / 2f);
        GLES20.glUniform1f(uA, ALPHA);
        buf.position(0);
        GLES20.glVertexAttribPointer(aP, 2, GLES20.GL_FLOAT, false, 5 * 4, buf);
        GLES20.glEnableVertexAttribArray(aP);
        buf.position(2);
        GLES20.glVertexAttribPointer(aC, 3, GLES20.GL_FLOAT, false, 5 * 4, buf);
        GLES20.glEnableVertexAttribArray(aC);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, n * 6);
        GLES20.glDisableVertexAttribArray(aP);                         // (never leave a client array enabled)
        GLES20.glDisableVertexAttribArray(aC);
    }

    public void release() {
        prog = 0;
    }
}
