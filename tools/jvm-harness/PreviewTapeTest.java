package com.fadcam.ui.faditor.tools.sound;

import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandEnvelopeShaper;

import java.util.Random;

/** VOX-3c/d: the preview's Before and After tapes share a scale, melt between each other, and the run-time words' maths. */
public final class PreviewTapeTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static BandedWaveformData data(float voice, float hiss) {
        int n = 1725;
        Random r = new Random(3);
        float[][] x = new float[4][n];
        for (int i = 0; i < n; i++) {
            float on = (i / 100) % 2 == 0 ? 1 : 0;
            x[1][i] = 0.2f * voice * on + 1e-4f;
            for (int b : new int[]{0, 2, 3}) x[b][i] = hiss * (0.8f + 0.2f * r.nextFloat());
        }
        return new BandedWaveformData(x, 345f, 5000, 0, new int[]{110, 950, 6300}, true);
    }

    static float mean(float[] x) { double s = 0; for (float v : x) s += v; return (float) (s / x.length); }

    public static void main(String[] a) {
        BandedWaveformData noisy = data(1, 0.05f), clean = data(1, 0.0005f);   // the hiss drops 40 dB
        PreviewTape t = new PreviewTape(noisy, clean, 0.2f, 1.15f, true);
        check(t.height(3, false) > 0.5f && t.height(3, true) < 0.05f,
                "40 dB of hiss gone is seen to go (" + t.height(3, false) + " -> " + t.height(3, true) + ")");
        float own = mean(BandEnvelopeShaper.shape(clean, 0.2f, 1.15f, true)[3]);
        check(own > 0.5f, "control: scaled to its own peak the cleaned hiss would stand as tall as before (" + own + ")");
        check(Math.abs(t.height(1, false) - t.height(1, true)) < 0.01f, "the voice stands as tall as it did");
        PreviewTape loud = new PreviewTape(noisy, data(3, 0.0005f), 0.2f, 1.15f, true);
        int max = 0;
        for (byte v : loud.at(1, 1).level(1, 0)) max = Math.max(max, v & 255);
        check(max <= 255 && loud.height(1, true) > loud.height(1, false), "a louder After grows and still fits its lane");
        int b0 = t.at(0, 1).level(3, 0)[900] & 255, m = t.at(0.5f, 1).level(3, 0)[900] & 255, b1 = t.at(1, 1).level(3, 0)[900] & 255;
        check(b0 > m && m > b1, "halfway through the switch the band is halfway down (" + b0 + ", " + m + ", " + b1 + ")");
        check(Math.abs(t.lengthMs - 5000) < 5, "the tape is as long as its sound");
        check((t.at(0, 0).level(1, 0)[50] & 255) == 0, "it starts flat and rises");

        check(RunTime.whole(4000, 15000, 54 * 60_000L) == 864_000 && RunTime.minutes(864_000) == 15, "54 min at 4 s per 15 s: 15 min");
        check(RunTime.whole(0, 15000, 60_000) == -1, "no figure when the preview was already there");
        check(RunTime.minutes(59_999) == 0 && RunTime.minutes(60_000) == 1 && RunTime.minutes(61_000) == 2, "minutes round up");
        check(RunTime.left(0.25f, 60_000) == 180_000 && RunTime.left(0.01f, 60_000) == -1 && RunTime.left(0.5f, 1000) == -1,
                "time left waits until there is enough to go on");
        int[] h = {100, 300, 80};
        check(DragRule.landing(0, 140, h) == 0 && DragRule.landing(0, 160, h) == 1 && DragRule.landing(0, 345, h) == 2 && DragRule.landing(0, 9999, h) == 2
                && DragRule.landing(2, -140, h) == 2 && DragRule.landing(2, -160, h) == 1 && DragRule.landing(2, -355, h) == 0 && DragRule.landing(1, 0, h) == 1,
                "a carried card takes a neighbour's place once past its middle, tall cards and short");
        System.out.println("PreviewTapeTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
