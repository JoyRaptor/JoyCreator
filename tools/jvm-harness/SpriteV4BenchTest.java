import com.fadcam.vislab.audio.HitCounts;
import com.fadcam.vislab.gl.SpriteClock;
import com.fadcam.vislab.studio.V4BenchJudge;

/**
 * VL-c / review V4: the plan the phone bench (SpriteSpeedBenchActivity) follows, run on the pure parts. The export
 * walks forward frame by frame on a fresh clock; the preview is pushed through V4BenchJudge.previewOrder (random
 * jumps, a reverse scrub, a forward run) on one clock. Own speed 1.5x and 0.7x, a frame per beat and per kick
 * (exact counts of a synthetic kick track, HitCounts). Every case must have 0 mismatches.
 *
 * <p>{@code java SpriteV4BenchTest fault} plants the old clock (SpriteClock.benchFaultOldTicks): the same checks
 * must then FAIL, which is how the check is known to see the bug. run-sprite-v4bench.sh runs both.</p>
 */
public class SpriteV4BenchTest {

    static int failures;

    public static void main(String[] args) {
        boolean fault = args.length > 0 && "fault".equals(args[0]);
        SpriteClock.benchFaultOldTicks = fault;
        System.out.println(fault ? "PLANTED FAULT: the old tick-counting clock (these checks must fail)" : "the clock as built");

        judgeParts();

        int rate = 22050;
        int frames = 10 * rate;
        float[] pcm = kickTrack(frames, rate, 120);
        HitCounts hits = HitCounts.scan(i -> pcm[i], frames, rate, 2048, 1.0 / 60.0, () -> false);

        parity("speed1.5", SpriteClock.OWN_SPEED, 1.5f, null);
        parity("speed0.7", SpriteClock.OWN_SPEED, 0.7f, null);
        parity("beat", SpriteClock.PER_BEAT, 1f, hits);
        parity("kick", SpriteClock.PER_KICK, 1f, hits);

        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    /** The judge itself, fault or not: these never depend on the clock. */
    static void judgeParts() {
        int[] order = V4BenchJudge.previewOrder(4);
        boolean noRepeat = true, inRange = true;
        for (int k = 0; k < order.length; k++) {
            if (k > 0 && order[k] == order[k - 1]) noRepeat = false;
            if (order[k] < 0 || order[k] >= V4BenchJudge.EXPORT_FRAMES) inRange = false;
        }
        check("judge: 80 moments, none twice in a row, all inside the export", order.length == 80 && noRepeat && inRange);
        check("judge: 1 s = frame 30 = 1000 ms; frame 1 = 33 ms", V4BenchJudge.momentMs(30) == 1000 && V4BenchJudge.momentMs(1) == 33);
        int[] refs = {0xFFE01010, 0xFF10E010, 0xFF1010E0, 0xFFE0E010};
        check("judge: a slightly off colour is its frame", V4BenchJudge.nearest(0xFF18E418, refs) == 1);
        check("judge: a colour near none is no frame", V4BenchJudge.nearest(0xFF808080, refs) == -1);
        check("judge: well apart colours are distinct", V4BenchJudge.distinct(refs));
        check("judge: two near colours are not", !V4BenchJudge.distinct(new int[]{0xFFE01010, 0xFFE81810}));
        check("judge: a no-frame read counts as a mismatch",
                V4BenchJudge.mismatches(new int[]{0, 1, 2}, new int[]{2, 0}, new int[]{2, -1}) == 1);
    }

    static void parity(String name, int mode, float speed, HitCounts hits) {
        int n = 8;
        float fps = 10f;
        int[] export = new int[V4BenchJudge.EXPORT_FRAMES];
        SpriteClock walking = new SpriteClock();
        for (int i = 0; i < export.length; i++) export[i] = frameAt(walking, mode, n, fps, speed, i, hits);
        int[] order = V4BenchJudge.previewOrder(7);
        int[] preview = new int[order.length];
        SpriteClock seeking = new SpriteClock();
        for (int k = 0; k < order.length; k++) preview[k] = frameAt(seeking, mode, n, fps, speed, order[k], hits);
        int bad = V4BenchJudge.mismatches(export, order, preview);
        int seen = V4BenchJudge.framesSeen(export, n);
        System.out.println("  result case=" + name + " moments=" + order.length + " mismatches=" + bad + " exportFrames=" + seen);
        check("V4 " + name + ": the preview shows the export's frame at every moment (" + bad + " differ)", bad == 0);
        check("V4 " + name + ": the export moves through every frame (" + seen + " of " + n + ")", seen == n);
    }

    /** What StudioVis gives SpriteLayers for export frame {@code i}: the moment, the counts, a 120 bpm beat phase. */
    static int frameAt(SpriteClock c, int mode, int n, float fps, float speed, int i, HitCounts hits) {
        double t = V4BenchJudge.momentMs(i) / 1000.0;
        if (hits != null) c.setCounts(hits.beatsAt(t), hits.kicksAt(t));
        else c.setCounts(-1, -1);
        c.setSteadySpeed(Float.NaN);
        float phase = (float) ((t * 2.0) % 1.0);
        float kickAge = (float) (t % 0.5);
        return c.step(mode, n, false, fps, speed, 0f, t, phase, kickAge, 0f);
    }

    /** Low thumps at {@code bpm}: 60 Hz, 80 ms, over nothing (as VisReviewTest and the phone bench make it). */
    static float[] kickTrack(int frames, int rate, int bpm) {
        float[] pcm = new float[frames];
        int every = rate * 60 / bpm, len = rate * 80 / 1000;
        for (int k = 0; k + len < frames; k += every) {
            for (int i = 0; i < len; i++) {
                float env = (float) Math.exp(-6.0 * i / len);
                pcm[k + i] = env * (float) Math.sin(2 * Math.PI * 60 * i / rate);
            }
        }
        return pcm;
    }

    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }
}
