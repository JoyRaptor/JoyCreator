import cc.joycreator.tape.PeakLine;

import java.util.Arrays;
import java.util.Random;

/** STU-tapeclip: see run-tapeclip.sh. */
public final class PeakLineTest {
    private static int good, bad;

    private static void check(boolean ok, String what) {
        if (ok) good++; else bad++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
    }

    public static void main(String[] args) {
        PeakLine none = new PeakLine(new float[0]);
        check(none.loudest() == 0 && none.max(0, 10) == 0, "no sound: nothing");

        float[] one = new float[100000];
        Arrays.fill(one, 0.4f);
        one[70001] = 0.9f;
        PeakLine p = new PeakLine(one);
        check(p.loudest() == 0.9f, "one short click in a long sound is its loudest: " + p.loudest());
        check(p.max(70001, 70002) == 0.9f && p.max(70000, 70001) == 0.4f && p.max(70002, 70003) == 0.4f, "close up it is in its own piece only");
        check(p.max(65000, 75000) == 0.9f, "far out it is still seen");
        check(p.max(-50, 5) == 0.4f && p.max(99999, 200000) == 0.4f && p.max(100000, 100009) == 0, "past the ends: no sound there");

        Random r = new Random(7);
        float[] any = new float[4321];
        for (int i = 0; i < any.length; i++) any[i] = r.nextFloat();
        PeakLine q = new PeakLine(any);
        boolean never = true, near = true;
        for (int i = 0; i < 20000; i++) {
            int from = r.nextInt(any.length), to = Math.min(any.length, from + 1 + r.nextInt(900)), more = (to - from) / 4 + 1;
            float in = 0, around = 0;
            for (int k = Math.max(0, from - more); k < Math.min(any.length, to + more); k++) {
                around = Math.max(around, any[k]);
                if (k >= from && k < to) in = Math.max(in, any[k]);
            }
            float m = q.max(from, to);
            never &= m >= in;
            near &= m <= around;
        }
        check(never, "a peak in the stretch is never missed");
        check(near, "and one from outside is at most a quarter of the stretch away");

        check(PeakLine.stand(1f, 0.5f, false) == 0.5f, "half as loud stands half as high");
        check(PeakLine.stand(1f, 1.2f, true) == 1f, "over the ceiling: flat against it");
        check(PeakLine.stand(1f, 1f, false) < 0.97f, "just at the ceiling and not over: not flat against it");
        check(PeakLine.stand(0.3f, 1.5f, true) == 0.3f * 1.5f, "a low band of a clipped sound keeps its own height");
        boolean up = true;
        for (float h = 0; h < 3; h += 0.01f) up &= PeakLine.stand(1f, h + 0.01f, false) >= PeakLine.stand(1f, h, false) && PeakLine.stand(1f, h, false) < 1f;
        check(up, "louder never stands lower, and never touches unless it is over");

        System.out.println(good + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
