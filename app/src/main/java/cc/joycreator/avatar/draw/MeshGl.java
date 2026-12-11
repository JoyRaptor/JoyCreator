package cc.joycreator.avatar.draw;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
/**
 * The pilot's bend mesh (al-app.js: {@code app.mesh}, the grid button of the stage's column, AVA-p 12-11): the triangles each
 * bending drawing is cut into, as thin violet lines over the character. While building only the part in hand shows its mesh; while
 * moving (Motion, Perform) every bending drawing does. A drawing that does not bend (a grid under two columns, {@code nx < 2}) and a
 * ghost (an onion skin) have none, as the pilot's.
 *
 * <p>{@link MeshLines#edges} (pure Java, checked on the JVM) makes the lines; {@link #draw} runs on the GL thread after the character, with its own small
 * program: one colour, lines, the character's own view transform.</p>
 */
public final class MeshGl {
    /** The pilot's line: violet at 75% ({@code rgba(167,139,250,.75)}). */
    public static final float R = 167 / 255f, G = 139 / 255f, B = 250 / 255f, A = 0.75f;
    /** The pilot's 0.6 px line, in its css pixels: dp here. */
    public static final float LINE_DP = 0.6f;

    private static final String VS = "attribute vec2 p;uniform vec4 uv;uniform vec2 ur;"
            + "void main(){vec2 q=p*uv.xy+uv.zw;gl_Position=vec4(q.x/ur.x*2.0-1.0,1.0-q.y/ur.y*2.0,0.0,1.0);}";
    private static final String FS = "precision mediump float;uniform vec4 uc;void main(){gl_FragColor=vec4(uc.rgb*uc.a,uc.a);}";

    private int pr, ap, uv, ur, uc, vb;
    private FloatBuffer scratch;

    /** Draws {@code lines} ({@link MeshLines#edges}) with the character's view, over what is on the surface. */
    public void draw(float[] lines, CharacterGl.View view, int width, int height, float density) {
        if (lines == null || lines.length < 4 || view == null || view.s == 0) return;
        if (pr == 0 && !build()) return;
        if (scratch == null || scratch.capacity() < lines.length) {
            scratch = ByteBuffer.allocateDirect(Math.max(lines.length, 1024) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        }
        scratch.clear();
        scratch.put(lines).flip();
        GLES20.glUseProgram(pr);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);    // (premultiplied, as the character's drawing)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vb);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, lines.length * 4, scratch, GLES20.GL_DYNAMIC_DRAW);
        GLES20.glEnableVertexAttribArray(ap);
        GLES20.glVertexAttribPointer(ap, 2, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glUniform4f(uv, view.s, view.s, view.ox, view.oy);
        GLES20.glUniform2f(ur, width, height);
        GLES20.glUniform4f(uc, R, G, B, A);
        GLES20.glLineWidth(Math.max(1f, Math.round(LINE_DP * density)));
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, lines.length / 2);
        GLES20.glDisableVertexAttribArray(ap);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private boolean build() {
        int vs = shader(GLES20.GL_VERTEX_SHADER, VS), fs = shader(GLES20.GL_FRAGMENT_SHADER, FS);
        if (vs == 0 || fs == 0) return false;
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, vs);
        GLES20.glAttachShader(p, fs);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            android.util.Log.w("AvatarRoom", "mesh program: " + GLES20.glGetProgramInfoLog(p));
            GLES20.glDeleteProgram(p);
            return false;
        }
        pr = p;
        ap = GLES20.glGetAttribLocation(p, "p");
        uv = GLES20.glGetUniformLocation(p, "uv");
        ur = GLES20.glGetUniformLocation(p, "ur");
        uc = GLES20.glGetUniformLocation(p, "uc");
        int[] b = new int[1];
        GLES20.glGenBuffers(1, b, 0);
        vb = b[0];
        return true;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            android.util.Log.w("AvatarRoom", "mesh shader: " + GLES20.glGetShaderInfoLog(s));
            GLES20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    /** The surface went away: the program and buffer are made again on the next draw (the old ones went with the context). */
    public void release() {
        pr = 0;
        vb = 0;
    }
}
