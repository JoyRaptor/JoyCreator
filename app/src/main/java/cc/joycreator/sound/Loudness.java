package cc.joycreator.sound;

import java.util.Arrays;

/** The loudest sample of every {@link #STEP_MS}, 0..255, placed by the moment each bit is heard at. */
final class Loudness {
    static final int STEP_MS = 20;

    private int[] steps = new int[1024];
    private int count;

    /** {@code samples} of {@code pcm}, channel by channel; the first is heard at {@code us}. What comes before 0 counts as 0. */
    void add(short[] pcm, int samples, int channels, int rate, long us) {
        int frames = samples / channels;
        double each = 1000.0 / rate, first = us / 1000.0;
        for (int f = 0, at = 0; f < frames; ) {
            int step = Math.max(0, (int) ((first + f * each) / STEP_MS));
            int to = (int) Math.min(frames, Math.max(f + 1, Math.ceil(((step + 1.0) * STEP_MS - first) / each)));
            int most = 0;
            for (; f < to; f++) for (int c = 0; c < channels; c++) most = Math.max(most, Math.abs(pcm[at++]));
            if (step >= steps.length) steps = Arrays.copyOf(steps, Math.max(steps.length * 2, step + 1));
            steps[step] = Math.max(steps[step], Math.min(255, most * 255 / 32768));
            count = Math.max(count, step + 1);
        }
    }

    int[] steps() { return Arrays.copyOf(steps, Math.max(1, count)); }

    /** {@code n} bars, 0..1, each the middle loudness of its part of the whole. */
    static float[] bars(int[] steps, int n) {
        float[] bars = new float[n];
        for (int i = 0; i < n && steps.length > 0; i++) {
            int a = (int) ((long) i * steps.length / n), b = Math.max(a + 1, (int) ((i + 1L) * steps.length / n));
            long sum = 0;
            for (int k = a; k < b; k++) sum += steps[k];
            bars[i] = sum / (float) (b - a) / 255f;
        }
        return bars;
    }
}
