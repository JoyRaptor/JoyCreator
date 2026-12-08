package com.fadcam.ui.faditor.motion.flow;

import android.content.res.AssetManager;
import android.opengl.GLES20;

import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;

import com.fadcam.ui.faditor.motion.FootageTrailPlan;
import com.fadcam.ui.faditor.motion.MotionBreaks;
import com.fadcam.ui.faditor.motion.MotionShutter;

import java.io.IOException;

/**
 * STU-7 video trails: the earlier frames a long trail on filmed video sums, kept on the GPU, and
 * the pass that sums them. The playing preview and the export each own one and drive it the same
 * way, so both draw {@link FootageTrailPlan}'s one answer.
 *
 * <p>Per output frame, in order: {@link #begin} picks this frame's slots (and makes room); the
 * host draws this frame's own one-frame smear into {@link #begin}'s target (its gather with
 * {@link FootageTrailPlan#ringShutter}, or the sharp frame when it cannot gather) and the sharp
 * frame into {@link #sharpTarget}; then {@link #draw} sums the plan into the host's destination.
 * A redraw of the same time reuses its slots, so the preview can draw a frame twice.</p>
 *
 * <p>Both rings are sized from the SOURCE picture ({@link FootageTrailPlan#capacity}), not the
 * size the frames are kept at, so a trail is as long in the preview as in the file. The sum runs
 * in linear light, up to eight frames a pass; a longer one carries its running average through
 * two scratch targets. GLES 2, one context, not thread-safe.</p>
 */
public final class FootageTrailRings {
    private static final int INPUTS = 8;

    private final AssetManager assets;
    private final Ring smeared = new Ring(), sharp = new Ring();
    private final int[] scratchTexture = new int[2], scratchFbo = new int[2];
    private final float[] w0 = new float[4], w1 = new float[4];
    private final int[] savedFramebuffer = new int[1], savedViewport = new int[4], savedActiveUnit = new int[1];
    private GlProgram program;
    private int width, height, capacity;
    private boolean released, capped;
    private int lastOldestAge;

    public FootageTrailRings(AssetManager assets) { this.assets = assets; }

    /**
     * Start the frame at {@code editorUs}, kept at {@code width} x {@code height}, of a source
     * picture {@code sourceWidth} x {@code sourceHeight}. {@code longestAngle} is the widest
     * shutter the clip's card ever takes (its keys included), so the rings hold the frames that
     * needs and no more, and keep their size while the keys change. Returns the framebuffer this
     * frame's own one-frame smear is drawn into, or 0 when the look sums no smear (Copies).
     */
    public int begin(MotionShutter.Controls c, int longestAngle, long editorUs, int width, int height,
                     int sourceWidth, int sourceHeight) throws GlUtil.GlException {
        requireOpen();
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid trail size");
        if (width != this.width || height != this.height) {
            releaseTextures();
            this.width = width;
            this.height = height;
        }
        int reach = (Math.max(c.angle(), longestAngle) + 359) / 360;
        capacity = Math.min(FootageTrailPlan.capacity(sourceWidth, sourceHeight, c.look()), reach);
        int slots = capacity + 1;   // this frame and the earlier ones
        smeared.ensure(c.look() != MotionShutter.Look.COPIES ? slots : 0, width, height);
        sharp.ensure(c.look() != MotionShutter.Look.SMEAR ? slots : 0, width, height);
        if (sharp.size > 0) sharp.slot(editorUs);
        return smeared.size > 0 ? smeared.fbo[smeared.slot(editorUs)] : 0;
    }

    /** Where this frame's sharp picture is kept for later frames, or 0 when the look uses none. */
    public int sharpTarget() {
        return sharp.size > 0 && sharp.count > 0 ? sharp.fbo[sharp.head] : 0;
    }

    /**
     * Sum this frame's trail into {@code destinationFbo}. {@code sharpCentreTexture} is this
     * frame's sharp picture (what the Mix keeps). Call after {@link #begin} and the host's draws.
     */
    public void draw(MotionShutter.Controls c, long editorUs, long periodUs, MotionBreaks breaks,
                     int sharpCentreTexture, int destinationFbo) throws IOException, GlUtil.GlException {
        requireOpen();
        var plan = FootageTrailPlan.of(c, editorUs, periodUs, history(editorUs), capacity, breaks);
        capped = plan.capped();
        lastOldestAge = plan.oldestAge();
        int n = plan.taps().size();
        int[] textures = new int[n];
        double[] weights = new double[n];
        for (int i = 0; i < n; i++) {
            var tap = plan.taps().get(i);
            textures[i] = tap.smeared() ? smeared.texture(tap.age())
                    : tap.age() == 0 ? sharpCentreTexture : sharp.texture(tap.age());
            weights[i] = tap.weight();
        }
        sum(textures, weights, destinationFbo);
    }

    /** Is the newest frame kept the one at {@code editorUs} (so {@link #draw} can run again)? */
    public boolean holds(long editorUs) {
        Ring a = smeared.size > 0 ? smeared : sharp;
        return a.size > 0 && a.count > 0 && a.times[a.head] == editorUs;
    }

    /** How far back the last {@link #draw} reached, in frames (diagnostics). */
    public int lastOldestAge() { return lastOldestAge; }

    /** Frames the first needed ring holds now, this one included (diagnostics). */
    public int kept() { return smeared.size > 0 ? smeared.count : sharp.count; }

    /** Did the last {@link #draw} want more earlier frames than the budget holds? */
    public boolean capped() { return capped; }

    /** Forget every earlier frame: a cut, a seek, a span end, a flush. */
    public void clear() {
        smeared.count = sharp.count = 0;
    }

    /** Keep only this frame: the frames before it are another place in the film (a source cut). */
    public void dropOlder() {
        smeared.count = Math.min(smeared.count, 1);
        sharp.count = Math.min(sharp.count, 1);
    }

    public void release() throws GlUtil.GlException {
        if (released) return;
        released = true;
        releaseTextures();
        GlProgram old = program;
        program = null;
        if (old != null) old.delete();
    }

    /** The GL context is gone: drop the names without GL calls. */
    public void abandon() {
        released = true;
        program = null;
        smeared.forget();
        sharp.forget();
        scratchTexture[0] = scratchTexture[1] = scratchFbo[0] = scratchFbo[1] = 0;
    }

    /** Editor times of the earlier frames every needed ring holds, newest first. */
    private long[] history(long editorUs) {
        Ring a = smeared.size > 0 ? smeared : sharp;
        int n = Math.max(0, a.count - 1);
        if (smeared.size > 0 && sharp.size > 0) n = Math.min(n, Math.max(0, sharp.count - 1));
        if (a.count == 0 || a.times[a.head] != editorUs) return new long[0];
        long[] times = new long[n];
        for (int age = 1; age <= n; age++) times[age - 1] = a.time(age);
        return times;
    }

    private void sum(int[] textures, double[] weights, int destinationFbo) throws IOException, GlUtil.GlException {
        int n = textures.length;
        double total = 0;
        for (double w : weights) total += w;
        if (!(total > 0)) throw new IllegalArgumentException("Empty trail");
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, savedFramebuffer, 0);
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, savedViewport, 0);
        GLES20.glGetIntegerv(GLES20.GL_ACTIVE_TEXTURE, savedActiveUnit, 0);
        boolean blend = GLES20.glIsEnabled(GLES20.GL_BLEND);
        boolean dither = GLES20.glIsEnabled(GLES20.GL_DITHER);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_DITHER);
        try {
            prepare();
            int[] passTextures = new int[INPUTS];
            float[] passWeights = new float[INPUTS];
            int carry = 0, ping = 0, next = 0;
            double done = 0;
            while (next < n) {
                int slots = carry == 0 ? INPUTS : INPUTS - 1;
                int take = Math.min(slots, n - next);
                double pass = 0;
                for (int i = 0; i < take; i++) pass += weights[next + i];
                double after = done + pass;
                int k = 0;
                if (carry != 0) {
                    passTextures[k] = carry;
                    passWeights[k++] = (float) (done / after);
                }
                for (int i = 0; i < take; i++) {
                    passTextures[k] = textures[next + i];
                    passWeights[k++] = (float) (weights[next + i] / after);
                }
                boolean last = next + take >= n;
                int target = destinationFbo;
                if (!last) {
                    ensureScratch();
                    target = scratchFbo[ping];
                }
                drawPass(passTextures, passWeights, k, target);
                if (!last) {
                    carry = scratchTexture[ping];
                    ping ^= 1;
                }
                done = after;
                next += take;
            }
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, savedFramebuffer[0]);
            GLES20.glViewport(savedViewport[0], savedViewport[1], savedViewport[2], savedViewport[3]);
            GLES20.glActiveTexture(savedActiveUnit[0]);
            if (blend) GLES20.glEnable(GLES20.GL_BLEND);
            if (dither) GLES20.glEnable(GLES20.GL_DITHER);
        }
    }

    private void drawPass(int[] textures, float[] weights, int count, int targetFbo) throws GlUtil.GlException {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo);
        GLES20.glViewport(0, 0, width, height);
        program.use();
        for (int i = 0; i < INPUTS; i++) {
            program.setSamplerTexIdUniform("uTex" + i, i < count ? textures[i] : textures[0], i);
            float w = i < count ? weights[i] : 0f;
            if (i < 4) w0[i] = w; else w1[i - 4] = w;
        }
        program.setFloatsUniform("uW0", w0);
        program.setFloatsUniform("uW1", w1);
        program.bindAttributesAndUniforms();
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GlUtil.checkGlError();
    }

    private void prepare() throws IOException, GlUtil.GlException {
        if (program != null) return;
        GlProgram candidate = new GlProgram(GpuPyramidFlow.read(assets, "fullscreen.vert"),
                GpuPyramidFlow.read(assets, "trail-accum.frag"));
        try {
            candidate.setBufferAttribute("aPosition", new float[]{-1, -1, 1, -1, -1, 1, 1, 1}, 2);
            program = candidate;
        } catch (RuntimeException failure) {
            try { candidate.delete(); } catch (GlUtil.GlException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    private void ensureScratch() throws GlUtil.GlException {
        for (int i = 0; i < 2; i++) {
            if (scratchTexture[i] != 0) continue;
            scratchTexture[i] = GlUtil.createTexture(width, height, false);
            scratchFbo[i] = GlUtil.createFboForTexture(scratchTexture[i]);
        }
    }

    private void releaseTextures() throws GlUtil.GlException {
        smeared.ensure(0, 0, 0);
        sharp.ensure(0, 0, 0);
        for (int i = 0; i < 2; i++) {
            if (scratchFbo[i] != 0) GlUtil.deleteFbo(scratchFbo[i]);
            if (scratchTexture[i] != 0) GlUtil.deleteTexture(scratchTexture[i]);
            scratchTexture[i] = scratchFbo[i] = 0;
        }
    }

    private void requireOpen() {
        if (released) throw new IllegalStateException("Footage trail rings have been released");
    }

    /** Frames newest first by editor time; slot {@code head} is the newest. */
    private static final class Ring {
        int[] texture = new int[0], fbo = new int[0];
        long[] times = new long[0];
        int size, head, count;

        /** {@code size} slots at {@code width} x {@code height}; a new size forgets every frame. */
        void ensure(int size, int width, int height) throws GlUtil.GlException {
            if (size == this.size) return;
            for (int i = 0; i < this.size; i++) {
                if (fbo[i] != 0) GlUtil.deleteFbo(fbo[i]);
                if (texture[i] != 0) GlUtil.deleteTexture(texture[i]);
            }
            texture = new int[size];
            fbo = new int[size];
            times = new long[size];
            this.size = 0;
            head = count = 0;
            for (int i = 0; i < size; i++) {
                texture[i] = GlUtil.createTexture(width, height, false);
                fbo[i] = GlUtil.createFboForTexture(texture[i]);
                this.size = i + 1;
            }
        }

        /** The slot for {@code timeUs}: the newest again when it is that time, else a new newest. */
        int slot(long timeUs) {
            if (count > 0 && times[head] == timeUs) return head;
            head = count == 0 ? 0 : (head + 1) % size;
            times[head] = timeUs;
            count = Math.min(count + 1, size);
            return head;
        }

        long time(int age) { return times[Math.floorMod(head - age, size)]; }

        int texture(int age) {
            if (age >= count) throw new IllegalStateException("Trail frame " + age + " is not kept");
            return texture[Math.floorMod(head - age, size)];
        }

        void forget() {
            texture = new int[0];
            fbo = new int[0];
            times = new long[0];
            size = head = count = 0;
        }
    }
}
