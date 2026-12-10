package com.fadcam.ui.faditor.compositor;

import android.opengl.GLES11Ext;
import android.opengl.GLES20;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * P010: copies one decoded video frame (an external OES texture plus its SurfaceTexture
 * transform) into a plain 2D texture laid out like an uploaded Bitmap: row 0 is the TOP of the
 * picture. That is the layout {@link MeshStampGl} samples, so a video frame can be bent by the
 * same stamp pictures use, with no second mesh shader.
 *
 * <p>Used by BOTH renderers: the preview ({@code FxPreviewTextureView}, live PiP decoder) and the
 * export ({@code GlPipFrameOverlay}, its surface reader). Same shader, same size rule
 * ({@link #sizeFor}), so the two cannot copy the frame differently.
 *
 * <p>One instance per GL thread. The caller's framebuffer, viewport and blend state come back
 * as they were. Any failure returns 0 and latches, and the caller draws the frame flat: a bent
 * video drawn flat is recoverable, a vanished one is not.
 */
public final class OesFrameCopy {

    private static final String TAG = "OesFrameCopy";

    /** Longest side of the copy. A PiP never needs more than the frame it is drawn into. */
    public static final int MAX_SIDE = 2048;
    /** Shortest side of the copy, so a tiny PiP still has pixels to bend. */
    public static final int MIN_SIDE = 16;

    private static final String VERTEX =
            "attribute vec2 aPosition;\n"
            + "varying vec2 vTex;\n"
            + "void main() {\n"
            // vTex.y = 1 is the TOP of the picture (SurfaceTexture convention). Writing it at
            // clip y = -1 puts it in framebuffer row 0, which is where a Bitmap upload puts its
            // top row too.
            + "  vTex = aPosition * 0.5 + 0.5;\n"
            + "  gl_Position = vec4(aPosition.x, -aPosition.y, 0.0, 1.0);\n"
            + "}\n";

    private static final String FRAGMENT =
            "#extension GL_OES_EGL_image_external : require\n"
            + "precision mediump float;\n"
            + "varying vec2 vTex;\n"
            + "uniform samplerExternalOES uOes;\n"
            + "uniform mat4 uTexMatrix;\n"
            + "void main() {\n"
            + "  gl_FragColor = texture2D(uOes, (uTexMatrix * vec4(vTex, 0.0, 1.0)).xy);\n"
            + "}\n";

    private int program;
    private int aPositionLoc = -1, uOesLoc = -1, uTexMatrixLoc = -1;
    private int texId, fboId, texW, texH;
    private FloatBuffer quad;
    private boolean degraded;

    private final int[] savedFbo = new int[1];
    private final int[] savedViewport = new int[4];

    /**
     * Size of the copy for a PiP drawn {@code wNorm} x {@code hNorm} of a {@code frameW} x
     * {@code frameH} frame: its drawn size in pixels, clamped to {@link #MIN_SIDE}..{@link #MAX_SIDE}
     * keeping its shape. Pure arithmetic, shared by both renderers.
     */
    @NonNull
    public static int[] sizeFor(float wNorm, float hNorm, int frameW, int frameH) {
        float w = Math.abs(wNorm) * Math.max(1, frameW);
        float h = Math.abs(hNorm) * Math.max(1, frameH);
        if (!(w > 0f) || !(h > 0f) || Float.isInfinite(w) || Float.isInfinite(h)) {
            return new int[]{MIN_SIDE, MIN_SIDE};
        }
        float down = Math.min(1f, MAX_SIDE / Math.max(w, h));
        w *= down;
        h *= down;
        return new int[]{
                Math.max(MIN_SIDE, Math.min(MAX_SIDE, Math.round(w))),
                Math.max(MIN_SIDE, Math.min(MAX_SIDE, Math.round(h)))};
    }

    public boolean isDegraded() { return degraded; }

    /**
     * Copy {@code oesTex} (sampled through {@code texMatrix}) into a {@code w} x {@code h} 2D
     * texture, top row first. Returns the texture id, valid until the next call, or 0.
     */
    public int copy(int oesTex, @NonNull float[] texMatrix, int w, int h) {
        if (degraded || oesTex == 0 || texMatrix.length < 16 || w <= 0 || h <= 0) return 0;
        boolean blend = false;
        boolean cull = false;
        boolean scissor = false;
        try {
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, savedFbo, 0);
            GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, savedViewport, 0);
            blend = GLES20.glIsEnabled(GLES20.GL_BLEND);
            cull = GLES20.glIsEnabled(GLES20.GL_CULL_FACE);
            scissor = GLES20.glIsEnabled(GLES20.GL_SCISSOR_TEST);
            if (!ensureProgram() || !ensureTarget(w, h)) return 0;
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId);
            GLES20.glViewport(0, 0, w, h);
            // Replace, never blend: the copy holds this frame's own pixels.
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
            GLES20.glUseProgram(program);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
            GLES20.glUniform1i(uOesLoc, 0);
            GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0);
            quad.position(0);
            GLES20.glEnableVertexAttribArray(aPositionLoc);
            GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, quad);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(aPositionLoc);
            return texId;
        } catch (RuntimeException e) {
            degraded = true;
            FLog.w(TAG, "frame copy failed; the bent video draws flat", e);
            return 0;
        } finally {
            try {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, savedFbo[0]);
                GLES20.glViewport(savedViewport[0], savedViewport[1], savedViewport[2], savedViewport[3]);
                if (blend) GLES20.glEnable(GLES20.GL_BLEND);
                if (cull) GLES20.glEnable(GLES20.GL_CULL_FACE);
                if (scissor) GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0);
            } catch (RuntimeException ignored) { }
            // Our own faults are ours to clear: the export's next checkGlError must only see its own.
            for (int i = 0; i < 8; i++) {
                try {
                    if (GLES20.glGetError() == GLES20.GL_NO_ERROR) break;
                } catch (RuntimeException ignored) {
                    break;
                }
            }
        }
    }

    private boolean ensureProgram() {
        if (program != 0) return true;
        int v = compile(GLES20.GL_VERTEX_SHADER, VERTEX);
        int f = compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT);
        if (v == 0 || f == 0) {
            if (v != 0) GLES20.glDeleteShader(v);
            if (f != 0) GLES20.glDeleteShader(f);
            degraded = true;
            return false;
        }
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            FLog.w(TAG, "link failed: " + GLES20.glGetProgramInfoLog(p));
            GLES20.glDeleteProgram(p);
            degraded = true;
            return false;
        }
        program = p;
        aPositionLoc = GLES20.glGetAttribLocation(p, "aPosition");
        uOesLoc = GLES20.glGetUniformLocation(p, "uOes");
        uTexMatrixLoc = GLES20.glGetUniformLocation(p, "uTexMatrix");
        quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[]{-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f});
        quad.position(0);
        return true;
    }

    private static int compile(int type, @NonNull String source) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, source);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            FLog.w(TAG, "compile failed: " + GLES20.glGetShaderInfoLog(s));
            GLES20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    /** The target texture, re-specified only when the size changes (same id, FBO stays valid). */
    private boolean ensureTarget(int w, int h) {
        if (texId == 0) {
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            texId = t[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            texW = texH = 0;
        }
        if (texW != w || texH != h) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            texW = w;
            texH = h;
        }
        if (fboId == 0) {
            int[] fb = new int[1];
            GLES20.glGenFramebuffers(1, fb, 0);
            fboId = fb[0];
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D, texId, 0);
            int status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
            if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                FLog.w(TAG, "copy FBO incomplete: 0x" + Integer.toHexString(status));
                degraded = true;
                return false;
            }
        }
        return true;
    }

    /** Free GL objects. Call on the owning GL thread. */
    public void release() {
        try {
            if (program != 0) GLES20.glDeleteProgram(program);
            if (fboId != 0) GLES20.glDeleteFramebuffers(1, new int[]{fboId}, 0);
            if (texId != 0) GLES20.glDeleteTextures(1, new int[]{texId}, 0);
        } catch (RuntimeException ignored) { }
        program = 0;
        fboId = 0;
        texId = 0;
        texW = texH = 0;
        degraded = false;
    }
}
