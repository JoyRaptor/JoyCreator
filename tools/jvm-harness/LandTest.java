package com.fadcam.vislab.audio;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** The land a song makes (Snow mountains, Spruce trees): the same on the phone as in the pilot, live as in Studio. */
public final class LandTest {
    private static int bad;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    private static Features at(double t) {
        Features f = new Features();
        f.bass = (float) (0.5 + 0.5 * Math.sin(t * 0.9));
        f.mid = (float) (0.5 + 0.5 * Math.sin(t * 0.31 + 1));
        f.high = (float) (0.5 + 0.5 * Math.sin(t * 2.3 + 2));
        f.level = (float) (0.5 + 0.5 * Math.sin(t * 0.07));
        return f;
    }

    private static double worst(float[] a, float[] b) {
        double w = 0;
        for (int i = 0; i < a.length; i++) w = Math.max(w, Math.abs(a[i] - b[i]));
        return w;
    }

    public static void main(String[] args) throws Exception {
        // The pilot's own numbers (land_parity.mjs).
        Land live = new Land();
        double t = 0;
        double[] steps = {1 / 60.0, 1 / 30.0, 0.021, 0.7};
        for (int i = 0; t < 400; i++) {
            double dt = steps[i % 50 == 49 ? 3 : i % 3];
            live.hear(at(t), dt);
            t += dt;
        }
        List<String> want = Files.readAllLines(Paths.get("tools/jvm-harness/fixtures/vislab_land.txt"));
        double off = Math.abs(Double.parseDouble(want.get(0)) - live.held());
        for (int i = 1; i < want.size(); i++) off = Math.max(off, Math.abs(Double.parseDouble(want.get(i)) - live.rows[(i - 1) * 29]));
        check("as the pilot has it, number for number (" + (want.size() - 1) + " of them, worst " + off + ")",
                want.size() > 1000 && off < 2e-5);

        // A whole song, heard step by step and looked up.
        int rate = 22050, fft = 2048, frames = rate * 40;
        double step = 1 / 60.0;
        float[] pcm = new float[frames];
        for (int i = 0; i < frames; i++) {
            double s = i / (double) rate;
            pcm[i] = (float) ((s % 7 < 3 ? 0.7 : 0.1) * Math.sin(2 * Math.PI * 70 * s) * Math.exp(-5 * (s % 0.5)) + 0.1 * Math.sin(2 * Math.PI * 900 * s) * (s % 5 < 2 ? 1 : 0));
        }
        HitCounts song = HitCounts.scan(i -> pcm[i], frames, rate, fft, step, () -> false);
        SpectrumAnalyzer sp = new SpectrumAnalyzer(fft);
        FeatureExtractor ex = new FeatureExtractor(rate, fft);
        Land heard = new Land(), stood = new Land();
        float[] in = new float[fft], wave = new float[fft];
        double apart = 0, late = 0;
        for (int n = 1; n <= 39 * 60; n++) {
            int from = (int) Math.round(n * step * rate) - fft;
            for (int i = 0; i < fft; i++) wave[i] = in[i] = from + i >= 0 && from + i < frames ? pcm[from + i] : 0f;
            heard.hear(ex.update(sp.analyze(in), wave, null, step), step);
            if (n % 45 != 0) continue;
            song.land(stood, n * step, 1f);
            apart = Math.max(apart, worst(heard.rows, stood.rows));
            late = Math.max(late, Math.abs(heard.held() - stood.held()));
        }
        check("Studio's, looked up, is what hearing the song gives (worst " + apart + ", clock " + late + ")", apart < 2e-4 && late < 1e-3);
        check("... and the song did shape it", Math.abs(stood.rows[3] - stood.rows[20 * Land.BANDS + 3]) > 0.005);

        // Reached by playing, by a jump back, by a jump on: one land.
        Land jumped = new Land();
        song.land(jumped, 39, 1f);
        song.land(jumped, 3.2, 1f);
        song.land(jumped, 21.4, 1f);
        Land straight = new Land();
        song.land(straight, 21.4, 1f);
        check("any moment has one land, however it was reached", worst(jumped.rows, straight.rows) == 0 && jumped.held() == straight.held());

        // Land that has been made never changes: half a second on, every row is the one before it.
        float[] was = straight.rows.clone();
        song.land(straight, 21.9, 1f);
        double moved = 0;
        for (int l = 0; l < Land.LEVELS; l++) {
            for (int k = 0; k < Land.ROWS - 300; k++) {
                for (int i = 0; i < Land.BANDS; i++) {
                    int o = (l * Land.ROWS + k) * Land.BANDS + i;
                    moved = Math.max(moved, Math.abs(straight.rows[o + Land.BANDS] - was[o]));
                }
            }
        }
        check("made land only moves back, it never changes shape (worst " + moved + ")", moved < 1e-6);

        check("sent once when it changed", straight.takeFresh() && !straight.takeFresh());
        song.land(straight, 21.95, 1f);
        check("... and not again within the same half second", !straight.takeFresh() && Math.abs(straight.held() - 0.45) < 1e-6);

        // No sound, and past a sound's end: quiet, never a crash.
        Land none = new Land();
        none.stand(new float[0], 12.3, 1f);
        check("silence lays flat land, with the made-up past behind it", none.rows[0] == 0f && none.rows[23 * 4] == 0f && none.rows[24 * 4] > 0.1f);
        song.land(none, 500, 2f);
        check("past the song's end: flat", none.rows[0] == 0f && none.rate() == 2f);
        song.land(none, 0, 0f);
        check("at its start: the made-up past; a stopped clip reads as its own speed", none.rows[0] > 0.1f && none.rate() == 1f);

        System.out.println(bad == 0 ? "PASS" : "FAILED " + bad);
        System.exit(bad == 0 ? 0 : 1);
    }
}
