package com.fadcam.vislab.audio;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

/**
 * Every beat and kick of a whole sound, found once from its start: how many have landed by any
 * moment is then a lookup, the same answer playing, scrubbing, exporting or after a reopen. A
 * count kept while listening only knows the part it heard, so a frame-per-beat sprite showed one
 * frame in the preview after a seek and another in the export.
 *
 * <p>It also keeps where the music has carried a look by each moment (the bar, the bass and level travelled): running
 * totals too, so a floor stood elsewhere in a preview jumped to than in the film (12-24).</p>
 *
 * <p>The analysis is VisLab's own, stepped as {@code SoundClock} steps it. Pure Java: the JVM
 * harness tests it.</p>
 */
public final class HitCounts {

    /** The sound's samples, -1..1. */
    public interface Pcm {
        float at(int index);
    }

    private final double step;
    private final int[] beatSteps, kickSteps;

    /** By step: 0..1 through the bar, bass travelled, level travelled. */
    private final float[] bar, bass, level;

    /** Every half second's bass, mids, highs and loudness, for the land a look drives past ({@link Land}). */
    private final float[] halves;

    /** Its map, finished, for looks made of the song ({@link Score}). */
    private final SongMap map;

    HitCounts(double step, @NonNull int[] beatSteps, @NonNull int[] kickSteps,
              @NonNull float[] bar, @NonNull float[] bass, @NonNull float[] level, @NonNull float[] halves,
              @NonNull SongMap map) {
        this.map = map;
        this.halves = halves;
        this.bar = bar;
        this.bass = bass;
        this.level = level;
        this.step = step;
        this.beatSteps = beatSteps;
        this.kickSteps = kickSteps;
    }

    /**
     * Listen to all of it.
     *
     * @param stop polled now and then
     * @return the counts, or null when stopped
     */
    public static HitCounts scan(@NonNull Pcm pcm, int frames, int rate, int fft, double step,
                                 @NonNull BooleanSupplier stop) {
        SpectrumAnalyzer spectrum = new SpectrumAnalyzer(fft);
        FeatureExtractor extractor = new FeatureExtractor(rate, fft);
        float[] mono = new float[fft], wave = new float[fft];
        Steps beats = new Steps(), kicks = new Steps();
        int total = (int) Math.floor(frames / (double) rate / step);
        float lastPhase = -1f;
        float[] bar = new float[Math.max(0, total) + 1], bass = new float[bar.length], level = new float[bar.length];
        int each = Math.max(1, (int) Math.round(Land.STEP / step));
        float[] halves = new float[(Math.max(0, total) + each - 1) / each * Land.BANDS];
        SongMap map = new SongMap(true);
        for (int n = 1; n <= total; n++) {
            if ((n & 255) == 0 && stop.getAsBoolean()) return null;
            int start = (int) Math.round(n * step * rate) - fft;
            for (int i = 0; i < fft; i++) {
                int s = start + i;
                mono[i] = s >= 0 && s < frames ? pcm.at(s) : 0f;
                wave[i] = mono[i];   // the spectrum may window its input in place
            }
            Features f = extractor.update(spectrum.analyze(mono), wave, null, step);
            if (lastPhase >= 0f && f.beatPhase < lastPhase - 0.5f) beats.add(n);
            lastPhase = f.beatPhase;
            if (f.punch > 0f) kicks.add(n);
            map.hear(f, step);
            bar[n] = f.barPhase;
            bass[n] = f.bassAcc;
            level[n] = f.levelAcc;
            int h = (n - 1) / each * Land.BANDS;
            halves[h] += f.bass / each;
            halves[h + 1] += f.mid / each;
            halves[h + 2] += f.high / each;
            halves[h + 3] += f.level / each;
        }
        return new HitCounts(step, beats.done(), kicks.done(), bar, bass, level, halves, map.finish());
    }

    /** Beats landed by {@code seconds} into the sound. */
    public long beatsAt(double seconds) {
        return landed(beatSteps, seconds);
    }

    /** Kicks landed by {@code seconds} into the sound. */
    public long kicksAt(double seconds) {
        return landed(kickSteps, seconds);
    }

    /** Puts {@code f}'s running totals (beat, bar, bass and level travelled) where the whole sound has them at {@code seconds}. */
    public void place(@NonNull Features f, double seconds) {
        double x = Math.max(0, Math.min(bar.length - 1, seconds / step));
        int n = (int) Math.floor(x), m = Math.min(bar.length - 1, n + 1);
        float k = (float) (x - n), b0 = bar[n], b1 = bar[m];
        if (b1 < b0 - 0.5f) b1 += 1f;        // into the next bar
        else if (b1 > b0 + 0.5f) b0 += 1f;   // a kick pulled the beat back over the line
        float b = b0 + (b1 - b0) * k;
        f.barPhase = b - (float) Math.floor(b);
        f.beatPhase = f.barPhase * 4f - (float) Math.floor(f.barPhase * 4f);
        f.bassAcc = bass[n] + (bass[m] - bass[n]) * k;
        f.levelAcc = level[n] + (level[m] - level[n]) * k;
        long beats = beatsAt(seconds);
        f.beat = beats == 0 ? 0f : (float) Math.exp(-Math.max(0, seconds - beatSteps[(int) beats - 1] * step) / 0.12);
    }

    /** The whole song's map. */
    @NonNull
    public SongMap map() {
        return map;
    }

    /** Stands {@code land} where this sound has it at {@code seconds}, for a clip running at {@code rate}. */
    public void land(@NonNull Land land, double seconds, float rate) {
        land.stand(halves, seconds, rate);
    }

    private long landed(@NonNull int[] steps, double seconds) {
        int n = (int) Math.floor(seconds / step + 1e-9);
        int i = Arrays.binarySearch(steps, n);
        return i >= 0 ? i + 1 : -i - 1;
    }

    private static final class Steps {
        private int[] v = new int[256];
        private int n;

        void add(int step) {
            if (n == v.length) v = Arrays.copyOf(v, n * 2);
            v[n++] = step;
        }

        int[] done() {
            return Arrays.copyOf(v, n);
        }
    }
}
