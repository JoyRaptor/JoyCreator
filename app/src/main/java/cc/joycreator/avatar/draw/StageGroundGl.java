package cc.joycreator.avatar.draw;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * The plain stage behind the character (audit item 6), as the pilot's {@code #stage}: a radial dark (#1a1a22 at the middle,
 * high up, #0d0d10 at 62%, #050507 at the rim; ellipse 120% x 90% centred at 50% / 38%) and its quiet grid (1 dp lines of
 * #2c2c35 at 16% every 32 dp, from the stage's top left). Drawn on the GL surface, under the character, because the surface
 * sits behind the window's views. One full-surface quad; the colours are worked out per pixel by a small program.
 *
 * <p>Call on the GL thread. {@link #release()} after the surface went away.</p>
 */
public final class StageGroundGl {
    private static final int GRID_DP = cc.joycreator.avatar.ui.RoomLook.GRID_DP;
    private static final float GRID_ALPHA = cc.joycreator.avatar.ui.RoomLook.GRID_ALPHA;

    private static final String VS = "attribute vec2 p; uniform vec2 sz; varying vec2 px;"
            + "void main(){ px = p; gl_Position = vec4(p.x/sz.x*2.0-1.0, 1.0-p.y/sz.y*2.0, 0.0, 1.0); }";
    // highp where the phone has it: a pixel position near 2000 is only good to about 2 px in mediump, and the grid lines would wobble
    private static final String FS = "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\nuniform vec2 sz; uniform float cell; uniform float hair; varying vec2 px;"
            + "const vec3 c0 = vec3(0.1020, 0.1020, 0.1333); const vec3 c1 = vec3(0.0510, 0.0510, 0.0627); const vec3 c2 = vec3(0.0196, 0.0196, 0.0275);"
            + "const vec3 ln = vec3(0.1725, 0.1725, 0.2078);"
            + "void main(){"
            + " vec2 d = (px - vec2(0.5, 0.38) * sz) / (vec2(1.2, 0.9) * sz);"
            + " float r = length(d);"
            + " vec3 col = r < 0.62 ? mix(c0, c1, r / 0.62) : mix(c1, c2, clamp((r - 0.62) / 0.38, 0.0, 1.0));"
            + " vec2 m = mod(px, cell);"
            + " float on = (m.x < hair || m.y < hair) ? " + GRID_ALPHA + " : 0.0;"
            + " gl_FragColor = vec4(mix(col, ln, on), 1.0); }";

    private int prog, aP, uSz, uCell, uHair;
    // the Spotlight veil (audit item 7): black at the pilot's 58% over everything, before the part in hand is drawn again on top
    private static final String VS_VEIL = "attribute vec2 p; uniform vec2 sz; void main(){ gl_Position = vec4(p.x/sz.x*2.0-1.0, 1.0-p.y/sz.y*2.0, 0.0, 1.0); }";
    private static final String FS_VEIL = "precision mediump float; uniform float a; void main(){ gl_FragColor = vec4(0.0, 0.0, 0.0, a); }";
    private int veil, vP, vSz, vA;
    private final FloatBuffer quad = ByteBuffer.allocateDirect(4 * 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();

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
        if (ok[0] == 0) android.util.Log.w("AvatarRoom", "stage ground program: " + GLES20.glGetProgramInfoLog(prog));
        aP = GLES20.glGetAttribLocation(prog, "p");
        uSz = GLES20.glGetUniformLocation(prog, "sz");
        uCell = GLES20.glGetUniformLocation(prog, "cell");
        uHair = GLES20.glGetUniformLocation(prog, "hair");
    }

    /** Paints the whole surface. The blend is switched off here and left for the character's drawing to set again. */
    public void draw(int width, int height, float density) {
        ensure();
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);                 // (client-side vertices: the character leaves its buffers bound)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glUseProgram(prog);
        GLES20.glUniform2f(uSz, width, height);
        GLES20.glUniform1f(uCell, GRID_DP * density);
        GLES20.glUniform1f(uHair, Math.max(1f, density));
        quad.clear();
        quad.put(new float[]{0, 0, width, 0, 0, height, width, height}).position(0);
        GLES20.glVertexAttribPointer(aP, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glEnableVertexAttribArray(aP);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aP);                         // (as BackdropGl: never leave a client array enabled)
    }

    /** Darkens what is drawn so far by {@code alpha} (premultiplied black over it). Leaves the blend on, as the character sets it. */
    public void veil(int width, int height, float alpha) {
        veilQuad(width, height, alpha, false);
    }

    private void veilQuad(int width, int height, float alpha, boolean multiply) {
        if (veil == 0) {
            veil = GLES20.glCreateProgram();
            GLES20.glAttachShader(veil, shader(GLES20.GL_VERTEX_SHADER, VS_VEIL));
            GLES20.glAttachShader(veil, shader(GLES20.GL_FRAGMENT_SHADER, FS_VEIL));
            GLES20.glLinkProgram(veil);
            vP = GLES20.glGetAttribLocation(veil, "p");
            vSz = GLES20.glGetUniformLocation(veil, "sz");
            vA = GLES20.glGetUniformLocation(veil, "a");
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glEnable(GLES20.GL_BLEND);
        if (multiply) GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_DST_ALPHA);   // (the colours times the alpha channel: veilHole)
        else GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glUseProgram(veil);
        GLES20.glUniform2f(vSz, width, height);
        GLES20.glUniform1f(vA, alpha);
        quad.clear();
        quad.put(new float[]{0, 0, width, 0, 0, height, width, height}).position(0);
        GLES20.glVertexAttribPointer(vP, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glEnableVertexAttribArray(vP);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(vP);
    }

    /**
     * The pilot's Spotlight (al-app.js outline 'spot', AVA-q1): black at {@code alpha} over the whole stage with a hole the shape
     * of what {@code coverage} draws, so everything under the lit parts (the skin round a picked eye too) keeps its full light.
     * The window is opaque, so its alpha channel is free for a moment: it is set to 1 - alpha, the lit parts' coverage is laid
     * over it (premultiplied: a = cov + (1 - alpha)(1 - cov)), the colours are multiplied by it, and it is put back to 1.
     */
    public void veilHole(int width, int height, float alpha, Runnable coverage) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glColorMask(false, false, false, true);
        GLES20.glClearColor(0, 0, 0, 1 - alpha);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        coverage.run();                                                     // (its masks draw in their own framebuffers and read alpha only)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glColorMask(true, true, true, false);
        veilQuad(width, height, 1f, true);
        GLES20.glColorMask(false, false, false, true);
        GLES20.glClearColor(0, 0, 0, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glColorMask(true, true, true, true);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }

    public void release() {
        veil = 0;
        prog = 0;
    }
}
