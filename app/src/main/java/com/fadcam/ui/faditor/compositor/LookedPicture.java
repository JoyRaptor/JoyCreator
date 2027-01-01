package com.fadcam.ui.faditor.compositor;

import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.effects.LookTablePass;
import com.fadcam.ui.faditor.model.ChromaKey;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * STU-pipfilter: a small video's picture through its look's colour table, for the preview ({@code FxPreviewTextureView}) and the film
 * ({@code BlendModeGlEffect}) alike. The table itself is {@link LookTablePass}, the main clip's.
 *
 * <p>The table must read the picture's own colour, not one darkened by a soft edge, and after the colour key, which looks for its
 * green in the picture as it was taken. So: the colour straight and the key taken out ({@link ChromaKey#GLSL_KEY_FN}), the table, and the
 * colour multiplied by its alpha again. What comes out needs no key any more, and keyed-out points carry no colour that could show at
 * the edge.</p>
 *
 * <p>One instance per GL thread. The caller's frame buffer, viewport and blend state come back as they were. Any failure gives 0: the
 * caller draws the picture without its look.</p>
 */
public final class LookedPicture {
    private static final String TAG = "LookedPicture";

    private static final String VERTEX =
            "attribute vec2 aPosition;\n"
            + "uniform float uTurnOver;\n"
            + "varying vec2 vUv;\n"
            + "void main() {\n"
            + "  vUv = aPosition * 0.5 + 0.5;\n"
            + "  if (uTurnOver > 0.5) vUv.y = 1.0 - vUv.y;\n"
            + "  gl_Position = vec4(aPosition, 0.0, 1.0);\n"
            + "}\n";

    private static final String FRAGMENT =
            "precision mediump float;\n"
            + "varying vec2 vUv;\n"
            + "uniform sampler2D uPicture;\n"
            + "uniform vec3 uKeyColor;\n"
            + "uniform vec4 uKeyParams;\n"
            + ChromaKey.GLSL_KEY_FN
            + "void main() {\n"
            + "  vec4 c = texture2D(uPicture, vUv);\n"
            + "  vec3 straight = clamp(c.rgb / max(c.a, 0.001), 0.0, 1.0);\n"
            + "  gl_FragColor = vec4(straight, fadKeyAlpha(straight, c.a, uKeyColor, uKeyParams));\n"
            + "}\n";

    private int program;
    private int aPosition, uTurnOver, uPicture, uKeyColor, uKeyParams;
    @Nullable private FloatBuffer quad;
    /** The straight and keyed picture, then the one through the table. */
    private final int[] tex = new int[2], fbo = new int[2];
    private int width, height;
    private boolean unavailable;
    private final int[] savedFbo = new int[1], savedViewport = new int[4];

    /**
     * {@code picture} (colour multiplied by its alpha, as every picture here is) through this look's table, {@code w} by {@code h}.
     * {@code turnOver} when its first row is the other end of what the caller reads. Only after {@link LookTablePass#ready} said yes.
     * Gives the texture, multiplied by its alpha and good until the next call, or 0.
     */
    public int draw(@NonNull LookTablePass table, @NonNull LookTablePass.Look look, int picture, boolean turnOver, int w, int h,
                    @NonNull float[] keyColor, @NonNull float[] keyParams) {
        if (unavailable || picture == 0 || w <= 0 || h <= 0) return 0;
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, savedFbo, 0);
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, savedViewport, 0);
        boolean blend = GLES20.glIsEnabled(GLES20.GL_BLEND), cull = GLES20.glIsEnabled(GLES20.GL_CULL_FACE),
                scissor = GLES20.glIsEnabled(GLES20.GL_SCISSOR_TEST);
        try {
            if (!ready(w, h)) return 0;
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
            GLES20.glViewport(0, 0, w, h);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0]);
            quad(picture, turnOver, keyColor, keyParams);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[1]);
            table.draw(look, tex[0]);
            // Times its own alpha: nothing of what is drawn is used, only what is there already.
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFuncSeparate(GLES20.GL_ZERO, GLES20.GL_DST_ALPHA, GLES20.GL_ZERO, GLES20.GL_ONE);
            quad(tex[0], false, keyColor, keyParams);
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ZERO);
            return tex[1];
        } catch (RuntimeException e) {
            unavailable = true;
            FLog.w(TAG, "a small video's look is not drawn on this device", e);
            return 0;
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, savedFbo[0]);
            GLES20.glViewport(savedViewport[0], savedViewport[1], savedViewport[2], savedViewport[3]);
            if (blend) GLES20.glEnable(GLES20.GL_BLEND); else GLES20.glDisable(GLES20.GL_BLEND);
            if (cull) GLES20.glEnable(GLES20.GL_CULL_FACE);
            if (scissor) GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }
    }

    private void quad(int picture, boolean turnOver, float[] keyColor, float[] keyParams) {
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, picture);
        GLES20.glUniform1i(uPicture, 0);
        GLES20.glUniform1f(uTurnOver, turnOver ? 1f : 0f);
        GLES20.glUniform3fv(uKeyColor, 1, keyColor, 0);
        GLES20.glUniform4fv(uKeyParams, 1, keyParams, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(aPosition);
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPosition);
    }

    private boolean ready(int w, int h) {
        if (program == 0) {
            int v = shader(GLES20.GL_VERTEX_SHADER, VERTEX), f = shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT), p = GLES20.glCreateProgram();
            GLES20.glAttachShader(p, v);
            GLES20.glAttachShader(p, f);
            GLES20.glLinkProgram(p);
            GLES20.glDeleteShader(v);
            GLES20.glDeleteShader(f);
            int[] ok = new int[1];
            GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
            if (ok[0] == 0) throw new IllegalStateException("link: " + GLES20.glGetProgramInfoLog(p));
            program = p;
            aPosition = GLES20.glGetAttribLocation(p, "aPosition");
            uTurnOver = GLES20.glGetUniformLocation(p, "uTurnOver");
            uPicture = GLES20.glGetUniformLocation(p, "uPicture");
            uKeyColor = GLES20.glGetUniformLocation(p, "uKeyColor");
            uKeyParams = GLES20.glGetUniformLocation(p, "uKeyParams");
            quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            quad.put(new float[]{-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f}).position(0);
        }
        if (w == width && h == height) return true;
        boolean first = tex[0] == 0;
        if (first) GLES20.glGenTextures(2, tex, 0);
        for (int t : tex) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t);
            if (first) {
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            }
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        }
        if (first) {
            GLES20.glGenFramebuffers(2, fbo, 0);
            for (int i = 0; i < 2; i++) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[i]);
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex[i], 0);
                int is = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
                if (is != GLES20.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("frame buffer 0x" + Integer.toHexString(is));
            }
        }
        width = w;
        height = h;
        return true;
    }

    private static int shader(int kind, String text) {
        int s = GLES20.glCreateShader(kind);
        GLES20.glShaderSource(s, text);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("compile: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    /** On the GL thread that drew. */
    public void release() {
        if (program != 0) GLES20.glDeleteProgram(program);
        if (tex[0] != 0) GLES20.glDeleteTextures(2, tex, 0);
        if (fbo[0] != 0) GLES20.glDeleteFramebuffers(2, fbo, 0);
        program = tex[0] = tex[1] = fbo[0] = fbo[1] = width = height = 0;
    }
}