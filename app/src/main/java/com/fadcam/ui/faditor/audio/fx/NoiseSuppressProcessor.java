package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/**
 * PERF-a / AUD-RAIN: a light live noise suppressor, the first thing the Voice chain does after the hum and the
 * rumble are gone.
 *
 * <p>The Voice chain had nothing that removes steady noise. Its gate only closes below -40 dB, so rain, a fan or
 * traffic under speech keep it open the whole time; then the presence boost and the compressor lift the noise with
 * the voice. On the PERF-4 audit's speech-in-rain fixture the chain took the voice from +4.9 dB to +1.2 dB
 * (scale-invariant SDR): "Enhance voice" made it worse ({@code tools/jvm-harness/run-rainvoice.sh}).</p>
 *
 * <p>How: 512-point frames every 256 samples (sqrt-Hann in and out, so with nothing to remove the voice comes back
 * as it went in). Per frequency, the noise is the slowly rising minimum of the smoothed power (it falls at once to
 * a quieter frame and climbs about 3 dB a second, so it follows rain that swells; in the first second it climbs fast to find the noise).
 * The price: a sound held perfectly steady for
 * several seconds (a long sung note, a test tone) is taken for noise and turned down; speech never holds still that
 * long. The gain is a decision-directed Wiener gain with a floor (default -15 dB: the noise is turned
 * down, never cut to a hole, which is what keeps it from "musical" chirps). One gain for all channels, so a stereo
 * image does not wander. Delay: 512 samples (10.7 ms at 48 kHz), the same in preview and export because both run
 * this chain. The noise estimate survives a seek: it belongs to the recording, not to the position.</p>
 *
 * <p>The phone's heavy clean-up (DeepFilterNet3, Clean up -> Remove background noise) stays the strong tool; this is
 * the live, every-frame one.</p>
 */
public final class NoiseSuppressProcessor extends BaseAudioProcessor {

    static final int N = 512, HOP = N / 2, BINS = N / 2 + 1;
    /** Smoothing of the per-bin power: about 60 ms at 48 kHz. */
    private static final float SMOOTH = 0.75f;
    /** How fast the noise floor may climb: 3 dB a second, and 40 dB a second in the first second (finding it). */
    private static final double RISE_DB_S = 3.0, FIND_DB_S = 40.0, FIND_S = 1.0;
    /** The minimum of a smoothed power sits below the noise's mean; this lifts it back. */
    private static final float BIAS = 1.6f;
    /**
     * The first frame may be a word, not the noise: the estimate starts 10 dB under it and climbs fast for the first
     * second, held down by every quieter frame (the gaps between words), so it settles on the noise, not the voice.
     */
    private static final float START = 0.1f;
    /** Decision-directed weight of the previous frame. */
    private static final float DD = 0.96f;

    private static final float[] WIN = window();
    private static final float[] COS = new float[N / 2], SIN = new float[N / 2];
    private static final int[] REV = new int[N];
    static {
        for (int k = 0; k < N / 2; k++) {
            COS[k] = (float) Math.cos(-2 * Math.PI * k / N);
            SIN[k] = (float) Math.sin(-2 * Math.PI * k / N);
        }
        int bits = Integer.numberOfTrailingZeros(N);
        for (int i = 0; i < N; i++) REV[i] = Integer.reverse(i) >>> (32 - bits);
    }

    private float floorGain = (float) Math.pow(10, -15 / 20.0);

    private int channelCount;
    private float rise, findRise;
    private int findFrames, framesSeen;
    private float[][] frame, ola, ready, re, im;
    private int fill;
    private float[] smooth, noise, prevGain, prevPost;
    private boolean noiseKnown;

    public NoiseSuppressProcessor() {}

    /** How far the noise is turned down at most, in dB (negative). -15 by default. */
    public void setFloorDb(float db) {
        floorGain = (float) Math.pow(10, Math.min(0f, db) / 20.0);
    }

    private static float[] window() {
        float[] w = new float[N];
        for (int i = 0; i < N; i++) w[i] = (float) Math.sqrt(0.5 - 0.5 * Math.cos(2 * Math.PI * i / N));   // periodic
        return w;
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat in) throws UnhandledAudioFormatException {
        if (in.encoding != C.ENCODING_PCM_16BIT) throw new UnhandledAudioFormatException(in);
        double fps = in.sampleRate / (double) HOP;
        rise = (float) Math.pow(10, RISE_DB_S / 10 / fps);
        findRise = (float) Math.pow(10, FIND_DB_S / 10 / fps);
        findFrames = (int) Math.round(FIND_S * fps);
        if (in.channelCount != channelCount || frame == null) {
            channelCount = in.channelCount;
            frame = new float[channelCount][N];
            ola = new float[channelCount][N];
            ready = new float[channelCount][HOP];
            re = new float[channelCount][N];
            im = new float[channelCount][N];
            smooth = new float[BINS];
            noise = new float[BINS];
            framesSeen = 0;
            prevGain = new float[BINS];
            prevPost = new float[BINS];
            noiseKnown = false;
        }
        return in;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remaining = inputBuffer.remaining();
        if (remaining == 0) return;
        ByteBuffer output = replaceOutputBuffer(remaining);
        output.order(ByteOrder.nativeOrder());
        ShortBuffer in = inputBuffer.asShortBuffer();
        ShortBuffer out = output.asShortBuffer();
        int frames = remaining / (2 * channelCount);
        for (int f = 0; f < frames; f++) {
            for (int ch = 0; ch < channelCount; ch++) {
                frame[ch][N - HOP + fill] = in.get() / 32768f;
                int v = Math.round(ready[ch][fill] * 32767f);
                out.put((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v)));
            }
            if (++fill == HOP) {
                processFrame();
                fill = 0;
            }
        }
        inputBuffer.position(inputBuffer.limit());
        output.limit(out.position() * 2);
    }

    private void processFrame() {
        for (int ch = 0; ch < channelCount; ch++) {
            float[] r = re[ch], m = im[ch], x = frame[ch];
            for (int i = 0; i < N; i++) { r[REV[i]] = x[i] * WIN[i]; m[REV[i]] = 0f; }
            fft(r, m);
        }
        final float up = framesSeen < findFrames ? findRise : rise;
        framesSeen++;
        for (int k = 0; k < BINS; k++) {
            float p = 0f;
            for (int ch = 0; ch < channelCount; ch++) p += re[ch][k] * re[ch][k] + im[ch][k] * im[ch][k];
            p /= channelCount;
            smooth[k] = noiseKnown ? SMOOTH * smooth[k] + (1 - SMOOTH) * p : p;
            noise[k] = noiseKnown ? Math.min(smooth[k], noise[k] * up) : smooth[k] * START;
            float n = Math.max(noise[k] * BIAS, 1e-12f);
            float post = p / n;
            float prio = DD * prevGain[k] * prevGain[k] * prevPost[k] + (1 - DD) * Math.max(post - 1f, 0f);
            float g = Math.max(floorGain, prio / (1f + prio));
            prevGain[k] = g;
            prevPost[k] = post;
            for (int ch = 0; ch < channelCount; ch++) {
                re[ch][k] *= g; im[ch][k] *= g;
                if (k > 0 && k < N / 2) { re[ch][N - k] *= g; im[ch][N - k] *= g; }
            }
        }
        noiseKnown = true;
        for (int ch = 0; ch < channelCount; ch++) {
            float[] r = re[ch], m = im[ch], o = ola[ch], x = frame[ch];
            // inverse by conjugation, re-ordered for the in-place transform
            for (int i = 0; i < N; i++) { m[i] = -m[i]; }
            bitReverse(r, m);
            fft(r, m);
            for (int i = 0; i < N; i++) o[i] += r[i] / N * WIN[i];
            System.arraycopy(o, 0, ready[ch], 0, HOP);
            System.arraycopy(o, HOP, o, 0, N - HOP);
            java.util.Arrays.fill(o, N - HOP, N, 0f);
            System.arraycopy(x, HOP, x, 0, N - HOP);
        }
    }

    private static void bitReverse(float[] r, float[] m) {
        for (int i = 0; i < N; i++) {
            int j = REV[i];
            if (i < j) {
                float t = r[i]; r[i] = r[j]; r[j] = t;
                t = m[i]; m[i] = m[j]; m[j] = t;
            }
        }
    }

    /** In-place radix-2 butterflies on bit-reversed input. */
    private static void fft(float[] r, float[] m) {
        for (int len = 2; len <= N; len <<= 1) {
            int half = len >> 1, step = N / len;
            for (int i = 0; i < N; i += len) {
                for (int k = 0; k < half; k++) {
                    float wr = COS[k * step], wi = SIN[k * step];
                    int a = i + k, b = a + half;
                    float vr = r[b] * wr - m[b] * wi, vi = r[b] * wi + m[b] * wr;
                    r[b] = r[a] - vr; m[b] = m[a] - vi;
                    r[a] += vr; m[a] += vi;
                }
            }
        }
    }

    @Override
    protected void onFlush() {
        // Buffers restart at a seek; the noise estimate is the recording's and stays.
        if (frame == null) return;
        for (int ch = 0; ch < channelCount; ch++) {
            java.util.Arrays.fill(frame[ch], 0f);
            java.util.Arrays.fill(ola[ch], 0f);
            java.util.Arrays.fill(ready[ch], 0f);
        }
        fill = 0;
    }

    @Override
    protected void onReset() {
        frame = null;
        channelCount = 0;
        noiseKnown = false;
        framesSeen = 0;
    }
}
