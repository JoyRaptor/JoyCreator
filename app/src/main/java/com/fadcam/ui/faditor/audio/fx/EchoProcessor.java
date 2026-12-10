package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/**
 * Echo card: the sound comes back after {@code delayMs}, each repeat {@code feedback} times the
 * last, laid over the dry sound at {@code mix}.
 *
 * <pre>d = line[now - delay];  line[now] = x + feedback * d;  y = x + mix * d</pre>
 *
 * <ul>
 *   <li>16-bit PCM, any channel count (mono and stereo alike), each channel its own line.</li>
 *   <li>Sample-rate aware: the delay is converted to frames at the configured rate.</li>
 *   <li>{@code mix == 0} passes every sample through bit-exact.</li>
 *   <li>Output goes through {@link SoftLimit}, so repeats on a loud clip bend, never clip.</li>
 *   <li>Deterministic, and {@link #onFlush} empties the line, so a seek or a new export starts
 *       silent rather than replaying echoes from wherever the playhead was.</li>
 *   <li><b>The tail is cut at the clip's end.</b> Like every processor in a clip's chain, this
 *       one sees only the clip's own samples; at end of stream it emits nothing more, so echoes
 *       still pending when the clip ends are dropped (a fade-out on the clip fades them first,
 *       because the volume envelope runs after the cards).</li>
 * </ul>
 */
public final class EchoProcessor extends BaseAudioProcessor {

    static final float MAX_DELAY_MS = 2000f;

    private volatile float delayMs = 300f;
    private volatile float feedback = 0.35f;
    private volatile float mix = 0.35f;

    private int sampleRate;
    private int channelCount;
    private float[] line;      // lineFrames * channelCount, interleaved
    private int lineFrames;
    private int writePos;

    public EchoProcessor() {}

    /** Values are clamped to the card's ranges; safe to call mid-stream. */
    public void setParams(float delayMs, float feedback, float mix) {
        this.delayMs = clamp(delayMs, 20f, MAX_DELAY_MS);
        this.feedback = clamp(feedback, 0f, 0.9f);
        this.mix = clamp(mix, 0f, 1f);
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat)
            throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw new UnhandledAudioFormatException(inputAudioFormat);
        }
        sampleRate = inputAudioFormat.sampleRate;
        channelCount = Math.max(1, inputAudioFormat.channelCount);
        lineFrames = (int) Math.ceil(MAX_DELAY_MS * sampleRate / 1000.0) + 2;
        line = new float[lineFrames * channelCount];
        writePos = 0;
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

        float m = mix, fb = feedback;
        int delay = Math.round(delayMs * sampleRate / 1000f);
        delay = Math.max(1, Math.min(lineFrames - 1, delay));
        int frames = remaining / (2 * channelCount);
        for (int f = 0; f < frames; f++) {
            int read = writePos - delay;
            if (read < 0) read += lineFrames;
            int wi = writePos * channelCount, ri = read * channelCount;
            for (int ch = 0; ch < channelCount; ch++) {
                short s = in.get();
                float x = s / 32768f;
                float d = line[ri + ch];
                float w = x + fb * d;
                // Bounded by the geometric series anyway (fb <= 0.9); the clamp only keeps a
                // pathological input from ever growing the line.
                line[wi + ch] = Math.max(-8f, Math.min(8f, w));
                out.put(m == 0f ? s : SoftLimit.toPcm16(x + m * d));
            }
            if (++writePos == lineFrames) writePos = 0;
        }
        inputBuffer.position(inputBuffer.limit());
        output.limit(out.position() * 2);
    }

    @Override
    protected void onFlush() {
        if (line != null) java.util.Arrays.fill(line, 0f);
        writePos = 0;
    }

    @Override
    protected void onReset() {
        line = null;
        lineFrames = 0;
        writePos = 0;
    }

    private static float clamp(float v, float lo, float hi) {
        if (Float.isNaN(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }
}
