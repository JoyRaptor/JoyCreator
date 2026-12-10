package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Reverb card, Freeverb-style (Jezar's public-domain design): per channel, eight damped comb
 * filters in parallel feed four all-pass filters in series.
 *
 * <ul>
 *   <li>{@code roomSize} 0..1 sets the comb feedback (0.70..0.98: a longer tail).</li>
 *   <li>{@code damping} 0..1 darkens the tail (the comb's one-pole low-pass).</li>
 *   <li>{@code mix} 0..1 crossfades dry to wet; {@code mix == 0} is bit-exact pass-through.</li>
 * </ul>
 *
 * <p>Each channel reverberates its own input; odd channels use Freeverb's stereo spread (+23
 * samples) so a stereo clip gets a wide room and a mono clip works the same with one set.
 * Delay lengths are Freeverb's 44.1 kHz tunings scaled to the configured rate, so the room
 * sounds the same size in a 48 kHz project. Deterministic; {@link #onFlush} empties every
 * filter. Output goes through {@link SoftLimit}. <b>The tail is cut at the clip's end</b>: the
 * processor sees only the clip's samples and emits nothing after end of stream.</p>
 */
public final class ReverbProcessor extends BaseAudioProcessor {

    private static final int[] COMB = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
    private static final int[] ALLPASS = {556, 441, 341, 225};
    private static final int SPREAD = 23;
    private static final float FIXED_GAIN = 0.015f;
    private static final float SCALE_WET = 3f;
    private static final float ALLPASS_FEEDBACK = 0.5f;

    private volatile float roomSize = 0.5f;
    private volatile float damping = 0.5f;
    private volatile float mix = 0.25f;

    private int channelCount;
    /** [channel][filter][samples] */
    private float[][][] comb, allpass;
    private int[][] combIdx, allpassIdx;
    private float[][] combStore;

    public ReverbProcessor() {}

    public void setParams(float roomSize, float damping, float mix) {
        this.roomSize = clamp01(roomSize);
        this.damping = clamp01(damping);
        this.mix = clamp01(mix);
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat)
            throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw new UnhandledAudioFormatException(inputAudioFormat);
        }
        channelCount = Math.max(1, inputAudioFormat.channelCount);
        double scale = inputAudioFormat.sampleRate / 44100.0;
        comb = new float[channelCount][COMB.length][];
        allpass = new float[channelCount][ALLPASS.length][];
        combIdx = new int[channelCount][COMB.length];
        allpassIdx = new int[channelCount][ALLPASS.length];
        combStore = new float[channelCount][COMB.length];
        for (int ch = 0; ch < channelCount; ch++) {
            int spread = (ch % 2 == 1) ? SPREAD : 0;
            for (int i = 0; i < COMB.length; i++) {
                comb[ch][i] = new float[Math.max(1, (int) Math.round((COMB[i] + spread) * scale))];
            }
            for (int i = 0; i < ALLPASS.length; i++) {
                allpass[ch][i] = new float[Math.max(1, (int) Math.round((ALLPASS[i] + spread) * scale))];
            }
        }
        return inputAudioFormat;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remaining = inputBuffer.remaining();
        if (remaining == 0) return;
        ByteBuffer output = replaceOutputBuffer(remaining);
        output.order(ByteOrder.nativeOrder());
        ShortBuffer in = inputBuffer.asShortBuffer();
        ShortBuffer out = output.asShortBuffer();

        float m = mix;
        float fb = roomSize * 0.28f + 0.7f;
        float damp1 = damping * 0.4f, damp2 = 1f - damp1;
        float wetGain = m * SCALE_WET, dryGain = 1f - m;
        int frames = remaining / (2 * channelCount);
        for (int f = 0; f < frames; f++) {
            for (int ch = 0; ch < channelCount; ch++) {
                short s = in.get();
                float x = s / 32768f;
                float input = x * FIXED_GAIN;
                float acc = 0f;
                float[][] cb = comb[ch];
                int[] ci = combIdx[ch];
                float[] st = combStore[ch];
                for (int i = 0; i < cb.length; i++) {
                    float[] buf = cb[i];
                    float o = buf[ci[i]];
                    float store = o * damp2 + st[i] * damp1;
                    if (Math.abs(store) < 1e-20f) store = 0f; // no denormal crawl in the tail
                    st[i] = store;
                    buf[ci[i]] = input + store * fb;
                    if (++ci[i] == buf.length) ci[i] = 0;
                    acc += o;
                }
                float[][] ab = allpass[ch];
                int[] ai = allpassIdx[ch];
                for (int i = 0; i < ab.length; i++) {
                    float[] buf = ab[i];
                    float bo = buf[ai[i]];
                    float o = bo - acc;
                    buf[ai[i]] = acc + bo * ALLPASS_FEEDBACK;
                    if (++ai[i] == buf.length) ai[i] = 0;
                    acc = o;
                }
                out.put(m == 0f ? s : SoftLimit.toPcm16(x * dryGain + acc * wetGain));
            }
        }
        inputBuffer.position(inputBuffer.limit());
        output.limit(out.position() * 2);
    }

    @Override
    protected void onFlush() {
        if (comb == null) return;
        for (int ch = 0; ch < channelCount; ch++) {
            for (float[] b : comb[ch]) Arrays.fill(b, 0f);
            for (float[] b : allpass[ch]) Arrays.fill(b, 0f);
            Arrays.fill(combIdx[ch], 0);
            Arrays.fill(allpassIdx[ch], 0);
            Arrays.fill(combStore[ch], 0f);
        }
    }

    @Override
    protected void onReset() {
        comb = null;
        allpass = null;
        combIdx = null;
        allpassIdx = null;
        combStore = null;
    }

    private static float clamp01(float v) {
        if (Float.isNaN(v)) return 0f;
        return Math.max(0f, Math.min(1f, v));
    }
}
