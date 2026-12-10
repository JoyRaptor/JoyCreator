package com.fadcam.opengl;

import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * The capture gadgets' layer (P090): one more textured quad in the watermark pass, a band near
 * the top of the frame. {@link GLWatermarkRenderer} draws it in the encoder pass and the preview
 * pass alike, so the gadgets are burned into the recording exactly as they are seen.
 *
 * <p>Kept out of the renderer's own (very long) file; it borrows the renderer's watermark shader.
 * The picture changes only a few times a second, so it is uploaded only when it changed (a new
 * bitmap or a new generation id), not on every frame or for both passes.</p>
 */
final class GadgetLayerGl {

    private static final String TAG = "GadgetLayerGl";
    /** Band top, as a fraction of the frame height from the top edge (clear of the very edge). */
    static final float TOP = 0.035f;
    /** Band height, as a fraction of the frame height. */
    static final float HEIGHT = 0.15f;

    @Nullable private volatile GLWatermarkRenderer.OverlayFrameSource source;
    private int textureId;
    private int texW = -1, texH = -1;
    @Nullable private Bitmap uploaded;
    private int uploadedGen;
    private FloatBuffer rect, uv;

    void setSource(@Nullable GLWatermarkRenderer.OverlayFrameSource s) {
        source = s;
    }

    /** GL thread, once the context exists. */
    void init() {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        textureId = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        float top = 1f - 2f * TOP;
        float bottom = top - 2f * HEIGHT;
        // TL, TR, BL, BR: the same winding as the visualiser strip.
        rect = buffer(new float[] {-1f, top, 1f, top, -1f, bottom, 1f, bottom});
        // T inverted, as the visualiser: a bitmap's first row is its top.
        uv = buffer(new float[] {0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f});
        texW = texH = -1;
        uploaded = null;
    }

    /** GL thread, after the frame and the watermark; current viewport = the frame. */
    void draw(int program, int positionHandle, int texCoordHandle, int samplerHandle) {
        GLWatermarkRenderer.OverlayFrameSource s = source;
        if (s == null || textureId == 0 || program == 0) return;
        try {
            int[] vp = new int[4];
            GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, vp, 0);
            if (vp[2] <= 0 || vp[3] <= 0) return;
            Bitmap bmp = s.renderFrame(vp[2], Math.max(1, Math.round(vp[3] * HEIGHT)), 1f);
            if (bmp == null || bmp.isRecycled()) return;
            GLES20.glUseProgram(program);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
            int gen = bmp.getGenerationId();
            if (bmp != uploaded || gen != uploadedGen) {
                if (bmp.getWidth() != texW || bmp.getHeight() != texH) {
                    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, bmp.getWidth(), bmp.getHeight(), 0,
                            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
                    texW = bmp.getWidth();
                    texH = bmp.getHeight();
                }
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp);
                uploaded = bmp;
                uploadedGen = gen;
            }
            GLES20.glEnable(GLES20.GL_BLEND);
            // Android bitmaps hold premultiplied colour, so blend as premultiplied (no dark fringes on the glow).
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glEnableVertexAttribArray(positionHandle);
            GLES20.glVertexAttribPointer(positionHandle, 2, GLES20.GL_FLOAT, false, 0, rect);
            GLES20.glEnableVertexAttribArray(texCoordHandle);
            GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, uv);
            GLES20.glUniform1i(samplerHandle, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(positionHandle);
            GLES20.glDisableVertexAttribArray(texCoordHandle);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
            GLES20.glUseProgram(0);
            GLES20.glDisable(GLES20.GL_BLEND);
        } catch (Exception e) {
            FLog.w(TAG, "gadget layer draw failed", e);
        }
    }

    /** The context is going away; forget the texture (it dies with the context). */
    void reset() {
        textureId = 0;
        texW = texH = -1;
        uploaded = null;
    }

    private static FloatBuffer buffer(float[] v) {
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).position(0);
        return b;
    }
}
