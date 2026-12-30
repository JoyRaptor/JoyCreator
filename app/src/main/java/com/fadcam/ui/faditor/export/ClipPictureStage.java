package com.fadcam.ui.faditor.export;

import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;

/**
 * One side of a transition in the editor, for clips with a look of their own: takes the clip's raw frame, a decoded
 * bitmap or a player's own surface, runs {@link ClipPicture} on it and gives a texture laid as an uploaded bitmap is, its
 * top row first. That is what the editor's transition shaders already read, so they need no other version.
 *
 * <p>Every method on the GL thread of one context; {@link #release} there too.</p>
 */
public final class ClipPictureStage {

    private static final String VERTEX = "#version 100\nattribute vec4 aFramePosition;\nuniform mat4 uTex;\n"
            + "varying vec2 vUv;\nvoid main() {\n  gl_Position = aFramePosition;\n"
            + "  vUv = (uTex * vec4(aFramePosition.xy * 0.5 + 0.5, 0.0, 1.0)).xy;\n}\n";
    private static final String FRAGMENT = "precision mediump float;\nvarying vec2 vUv;\nuniform SAMPLER uFrame;\n"
            + "void main() { gl_FragColor = texture2D(uFrame, vUv); }\n";
    /** Top to bottom: v becomes 1 - v. */
    private static final float[] UPSIDE_DOWN = {1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1};

    @NonNull private final ClipPicture picture;
    @Nullable private GlProgram flat, live;
    private int upload;
    @Nullable private Bitmap uploaded;
    /** {texture, frame buffer, width, height}: the frame with its foot at 0, and the finished picture turned back. */
    @Nullable private int[] in, out;

    public ClipPictureStage(@NonNull ClipPicture picture) { this.picture = picture; }

    /** The clip's picture from a decoded frame of it. */
    public int draw(@NonNull Bitmap frame, long timeUs) throws GlUtil.GlException {
        if (upload == 0) upload = GlUtil.generateTexture();
        if (uploaded != frame && !frame.isRecycled()) {
            GlUtil.bindTexture(GLES20.GL_TEXTURE_2D, upload, GLES20.GL_LINEAR);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, frame, 0);
            uploaded = frame;
            in = target(in, frame.getWidth(), frame.getHeight());
        }
        if (flat == null) flat = program("sampler2D", "");
        copy(flat, upload, UPSIDE_DOWN, in);
        return finish(timeUs);
    }

    /** The clip's picture from what its player last put on a surface; {@code matrix} is that surface texture's own. */
    public int draw(int liveTexture, @NonNull float[] matrix, int width, int height, long timeUs)
            throws GlUtil.GlException {
        in = target(in, width, height);
        uploaded = null;
        if (live == null) live = program("samplerExternalOES", "#extension GL_OES_EGL_image_external : require\n");
        copy(live, liveTexture, matrix, in);
        return finish(timeUs);
    }

    private int finish(long timeUs) throws GlUtil.GlException {
        int done = picture.draw(in[0], in[2], in[3], timeUs);
        out = target(out, picture.width(), picture.height());
        if (flat == null) flat = program("sampler2D", "");
        copy(flat, done, UPSIDE_DOWN, out);
        return out[0];
    }

    private static GlProgram program(String sampler, String head) throws GlUtil.GlException {
        GlProgram p = new GlProgram(VERTEX, "#version 100\n" + head + FRAGMENT.replace("SAMPLER", sampler));
        p.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4);
        return p;
    }

    private static void copy(GlProgram p, int texture, float[] matrix, int[] to) throws GlUtil.GlException {
        int[] frame = new int[1], port = new int[4];
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, frame, 0);
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, port, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, to[1]);
        GLES20.glViewport(0, 0, to[2], to[3]);
        p.use();
        p.setSamplerTexIdUniform("uFrame", texture, 0);
        p.setFloatsUniform("uTex", matrix);
        p.bindAttributesAndUniforms();
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]);
        GLES20.glViewport(port[0], port[1], port[2], port[3]);
    }

    private static int[] target(@Nullable int[] have, int w, int h) throws GlUtil.GlException {
        if (have != null && have[2] == w && have[3] == h) return have;
        drop(have);
        int tex = GlUtil.createTexture(w, h, false);
        return new int[]{tex, GlUtil.createFboForTexture(tex), w, h};
    }

    private static void drop(@Nullable int[] t) {
        if (t == null) return;
        GLES20.glDeleteFramebuffers(1, new int[]{t[1]}, 0);
        GLES20.glDeleteTextures(1, new int[]{t[0]}, 0);
    }

    /** The size of the last picture handed back. */
    public int width() { return out == null ? 0 : out[2]; }

    public int height() { return out == null ? 0 : out[3]; }

    /** The context this drew in is gone: nothing to let go of, everything to make again. */
    public void forget() {
        picture.forget();
        in = out = null;
        upload = 0;
        uploaded = null;
        flat = live = null;
    }

    public void release() {
        picture.release();
        drop(in);
        drop(out);
        in = out = null;
        if (upload != 0) GLES20.glDeleteTextures(1, new int[]{upload}, 0);
        upload = 0;
        uploaded = null;
        try {
            if (flat != null) flat.delete();
            if (live != null) live.delete();
        } catch (GlUtil.GlException e) {
            com.fadcam.FLog.w("ClipPictureStage", "release: " + e);
        }
        flat = live = null;
    }
}
