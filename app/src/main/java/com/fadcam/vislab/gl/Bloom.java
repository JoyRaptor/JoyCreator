package com.fadcam.vislab.gl;

import android.opengl.GLES30;

import androidx.annotation.NonNull;

/**
 * Dual-filter bloom (Bjorge, ARM, SIGGRAPH 2015): downsample with a bright-pass on the first
 * step, then upsample adding each level into the next larger one. Built for phone GPUs: every
 * pass is a handful of bilinear taps at half resolution or less.
 *
 * <p>Each level spreads the light twice as many pixels as the one before, so the levels are shared
 * out by the picture's size ({@link #weights}): the glow is as wide in a small preview as in a large film.</p>
 */
final class Bloom {

    /** Six at the size looks are made at, two more for a picture four times as large. */
    private static final int MOST = 8;
    private static final float LOOK_SIZE = 720f;

    private final GlTarget[] levels = new GlTarget[MOST];
    private final float[] share = new float[MOST];
    private int w, h;
    /** How much light the last {@link #run} added up, in levels; the Finish pass divides by it. */
    int used = 3;

    void ensure(int fullW, int fullH, @NonNull GlTarget.Format fmt) {
        if (fullW == w && fullH == h && levels[0] != null) return;
        free();
        w = fullW;
        h = fullH;
        int bw = Math.max(1, fullW >> 1), bh = Math.max(1, fullH >> 1);
        for (int i = 0; i < levels.length; i++) {
            levels[i] = GlTarget.create(bw, bh, fmt, 1, true);
            bw = Math.max(1, bw >> 1);
            bh = Math.max(1, bh >> 1);
        }
    }

    int result() {
        return levels[0].tex();
    }

    /**
     * The share of each level in a glow {@code n} levels wide at 720 pixels, in a picture {@code shortSide} pixels
     * on its short side. Together always {@code n}; what is finer than the first level can show stays in it, and
     * what is wider than the last in that.
     *
     * @return how many levels to draw (two at least: a level's own share is applied as the next is added to it)
     */
    static int weights(int n, int shortSide, @NonNull float[] out) {
        double shift = Math.log(shortSide / LOOK_SIZE) / Math.log(2);
        java.util.Arrays.fill(out, 0f);
        int count = 2;
        for (int i = 0; i < n; i++) {
            double at = Math.max(0, Math.min(out.length - 1, i + shift));
            int k = (int) Math.floor(at);
            float over = (float) (at - k);
            if (over < 0.001f || k + 1 >= out.length) over = 0f;
            out[k] += 1f - over;
            if (over > 0f) out[k + 1] += over;
            count = Math.max(count, over > 0f ? k + 2 : k + 1);
        }
        return count;
    }

    void run(@NonNull VisRenderer r, @NonNull GlTarget src, float threshold, float radius) {
        int n = 3 + Math.round(Math.max(0f, Math.min(1f, radius)) * 3f);
        used = n;
        n = weights(n, Math.min(src.w, src.h), share);
        GLES30.glDisable(GLES30.GL_BLEND);
        GlProgram down = r.program("fullscreen.vert", "bloom_down.frag");
        int fromTex = src.tex(), fromW = src.w, fromH = src.h;
        for (int i = 0; i < n; i++) {
            GlTarget dst = levels[i];
            r.bindTarget(dst);
            r.useBare(down);
            r.tex(down, "uSrc", fromTex, 0);
            GLES30.glUniform2f(down.u("uHalf"), 0.5f / fromW, 0.5f / fromH);
            GLES30.glUniform4f(down.u("uBloomCfg"), threshold, 0.4f, i == 0 ? 1f : 0f, 0f);
            r.drawFullscreen();
            fromTex = dst.tex();
            fromW = dst.w;
            fromH = dst.h;
        }
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_CONSTANT_ALPHA);   // the level itself by its share
        GlProgram up = r.program("fullscreen.vert", "bloom_up.frag");
        for (int i = n - 1; i > 0; i--) {
            GlTarget s = levels[i], d = levels[i - 1];
            r.bindTarget(d);
            r.useBare(up);
            r.tex(up, "uSrc", s.tex(), 0);
            GLES30.glUniform2f(up.u("uHalf"), 0.5f / s.w, 0.5f / s.h);
            GLES30.glUniform1f(up.u("uWeight"), i == n - 1 ? share[i] : 1f);
            GLES30.glBlendColor(0f, 0f, 0f, share[i - 1]);
            r.drawFullscreen();
        }
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
    }

    void free() {
        for (int i = 0; i < levels.length; i++) {
            GlTarget.free(levels[i]);
            levels[i] = null;
        }
        w = h = 0;
    }
}
