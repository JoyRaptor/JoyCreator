import com.fadcam.ui.faditor.motion.FootageTrailPlan;
import com.fadcam.ui.faditor.motion.MotionBreaks;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.motion.MotionShutter.Controls;
import com.fadcam.ui.faditor.motion.MotionShutter.Look;
import com.fadcam.ui.faditor.motion.MotionShutter.Timing;

/**
 * STU-7 video trails: FootageTrailPlan, the one answer preview and export both draw for a long
 * trail on filmed video. Run by run-footagetrail.sh, which also plants faults in a copy of the
 * source and expects each to fail here.
 */
public final class FootageTrailPlanTest {
    private static int assertions;
    private static final long P = 33_333;           // 30 fps on the editor clock
    private static final long C = 2_000_000;         // this frame

    public static void main(String[] args) {
        oneFrameShuttersAreNotTrails();
        smearSumsEveryFrameInTheWindow();
        fadeWeighsOlderFramesLess();
        copiesUseTheSharpFramesNearThePoses();
        bothIsHalfOfEach();
        mixKeepsTheSharpFrame();
        fencesAndSeeksStopTheTrail();
        theBudgetCapsAndSaysSo();
        bothHostsDrawTheRings();
        System.out.println("FootageTrailPlanTest: " + assertions + " assertions");
    }

    static Controls trail(int frames, int fade, Look look, int copies, int mix) {
        return new Controls(frames * 360, Timing.TRAILING, 0, mix, fade, look, copies);
    }

    static long[] history(int n) {
        long[] h = new long[n];
        for (int i = 0; i < n; i++) h[i] = C - (i + 1) * P;
        return h;
    }

    static double sum(FootageTrailPlan.Plan p) {
        double s = 0;
        for (var t : p.taps()) s += t.weight();
        return s;
    }

    static double weight(FootageTrailPlan.Plan p, int age, boolean smeared) {
        double s = 0;
        for (var t : p.taps()) if (t.age() == age && t.smeared() == smeared) s += t.weight();
        return s;
    }

    static void oneFrameShuttersAreNotTrails() {
        check(!FootageTrailPlan.wants(Controls.NATURAL), "a camera shutter is not a footage trail");
        check(!FootageTrailPlan.wants(new Controls(360, Timing.CENTERED, 0, 100)), "one frame is the one-frame route");
        check(FootageTrailPlan.wants(new Controls(720, Timing.TRAILING, 0, 100)),
                "two frames on filmed video is a trail: the one-frame route reaches one frame back only");
        var two = FootageTrailPlan.of(new Controls(720, Timing.CENTERED, 0, 100), C, P, history(8), 16, MotionBreaks.none());
        check(two.oldestAge() == 1 && Math.abs(weight(two, 0, true) - 0.5) < 1e-9,
                "a two-frame shutter is this frame's smear and the one before, equally: " + two.taps());
        check(FootageTrailPlan.wants(trail(4, 0, Look.SMEAR, 4, 100)), "four frames is a trail");
        var p = FootageTrailPlan.of(Controls.NATURAL, C, P, history(8), 16, MotionBreaks.none());
        check(p.taps().size() == 1 && !p.taps().get(0).smeared() && p.oldestAge() == 0, "no trail: the sharp frame alone");
        var ring = FootageTrailPlan.ringShutter(trail(8, 60, Look.COPIES, 5, 40));
        check(ring.angle() == 360 && ring.mixPercent() == 100 && ring.fadePercent() == 0 && ring.look() == Look.SMEAR,
                "each ring frame is gathered over exactly one frame, plain");
    }

    static void smearSumsEveryFrameInTheWindow() {
        var p = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 100), C, P, history(20), 16, MotionBreaks.none());
        check(Math.abs(sum(p) - 1) < 1e-9, "weights add to 1: " + sum(p));
        check(p.oldestAge() == 7, "an eight-frame smear reaches seven frames back: " + p.oldestAge());
        for (int age = 0; age <= 7; age++) {
            check(Math.abs(weight(p, age, true) - 1.0 / 8) < 1e-9, "frame " + age + " carries an equal share");
        }
        check(!p.usesSharp() && p.usesSmeared(), "smear draws only the smeared ring");
        check(!p.capped(), "not capped");
    }

    static void fadeWeighsOlderFramesLess() {
        var p = FootageTrailPlan.of(trail(8, 100, Look.SMEAR, 4, 100), C, P, history(20), 16, MotionBreaks.none());
        for (int age = 1; age <= 7; age++) {
            check(weight(p, age, true) < weight(p, age - 1, true), "frame " + age + " is fainter than the newer one");
        }
        check(Math.abs(sum(p) - 1) < 1e-9, "faded weights still add to 1");
    }

    static void copiesUseTheSharpFramesNearThePoses() {
        var c = trail(8, 0, Look.COPIES, 3, 100);
        var p = FootageTrailPlan.of(c, C, P, history(20), 16, MotionBreaks.none());
        check(!p.usesSmeared() && p.usesSharp(), "copies draw only real sharp frames");
        check(Math.abs(sum(p) - 1) < 1e-9, "copy weights add to 1");
        var poses = c.trailPoses(C, P, 3, MotionBreaks.none());
        for (long pose : poses.timesUs()) {
            int age = (int) Math.round((C - pose) / (double) P);
            check(weight(p, age, false) > 0, "the frame nearest the pose at " + pose + " is drawn (age " + age + ")");
        }
        int drawn = 0;
        for (var t : p.taps()) if (t.weight() > 0) drawn++;
        check(drawn == 3, "three copies are three frames, not a smear: " + drawn);
    }

    static void bothIsHalfOfEach() {
        var p = FootageTrailPlan.of(trail(6, 0, Look.BOTH, 3, 100), C, P, history(20), 16, MotionBreaks.none());
        double smear = 0, sharp = 0;
        for (var t : p.taps()) if (t.smeared()) smear += t.weight(); else sharp += t.weight();
        check(Math.abs(smear - 0.5) < 1e-9 && Math.abs(sharp - 0.5) < 1e-9, "both: half smear, half copies");
    }

    static void mixKeepsTheSharpFrame() {
        var p = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 25), C, P, history(20), 16, MotionBreaks.none());
        check(Math.abs(weight(p, 0, false) - 0.75) < 1e-9, "mix 25: three quarters of the sharp frame");
        check(Math.abs(sum(p) - 1) < 1e-9, "mixed weights add to 1");
        var off = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 0), C, P, history(20), 16, MotionBreaks.none());
        check(off.taps().size() == 1 && !off.taps().get(0).smeared(), "mix 0 is the sharp frame");
    }

    static void fencesAndSeeksStopTheTrail() {
        var fence = new MotionBreaks.Builder().add(C - 3 * P - P / 2).build();
        var p = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 100), C, P, history(20), 16, fence);
        check(p.oldestAge() <= 3, "nothing from before a span end or cut: oldest " + p.oldestAge());
        check(Math.abs(sum(p) - 1) < 1e-9, "fenced weights add to 1");
        long[] seek = history(10);
        seek[3] = C + 5 * P;   // the player jumped back: older entries are another place in the film
        var s = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 100), C, P, seek, 16, MotionBreaks.none());
        check(s.oldestAge() == 3, "a seek ends the trail: oldest " + s.oldestAge());
        long[] gap = history(10);
        for (int i = 2; i < gap.length; i++) gap[i] -= 20 * P;  // a jump in the source
        var g = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 100), C, P, gap, 16, MotionBreaks.none());
        check(g.oldestAge() == 2, "frames far outside the window are not used: oldest " + g.oldestAge());
    }

    static void theBudgetCapsAndSaysSo() {
        int hd = FootageTrailPlan.capacity(1920, 1080, Look.SMEAR);
        int uhd = FootageTrailPlan.capacity(3840, 2160, Look.SMEAR);
        check(hd >= 8 && uhd < hd && uhd >= 1, "the ring fits the budget: 1080p " + hd + ", 4K " + uhd);
        check(FootageTrailPlan.capacity(1920, 1080, Look.BOTH) <= hd / 2 + 1, "both rings share the budget");
        check(FootageTrailPlan.capacity(16, 16, Look.SMEAR) == FootageTrailPlan.MAX_FRAMES, "never past 32 frames");
        var p = FootageTrailPlan.of(trail(16, 0, Look.SMEAR, 4, 100), C, P, history(40), 5, MotionBreaks.none());
        check(p.capped() && p.oldestAge() == 5, "a ring of five draws five frames back and says capped");
        check(Math.abs(sum(p) - 1) < 1e-9, "capped weights add to 1");
    }

    /**
     * The preview and the export draw the same rings (FootageTrailRings), sized from the SOURCE
     * picture in both, so a trail is as long in the preview as in the file.
     */
    static void bothHostsDrawTheRings() {
        String rings = read("app/src/main/java/com/fadcam/ui/faditor/motion/flow/FootageTrailRings.java");
        check(rings.contains("FootageTrailPlan.of(") && rings.contains("FootageTrailPlan.capacity(sourceWidth, sourceHeight"),
                "the rings draw the plan, with a budget from the source picture");
        String export = read("app/src/main/java/com/fadcam/ui/faditor/export/HighFootageExportEffect.java");
        check(export.contains("new FootageTrailRings(") && export.contains("FootageTrailPlan.wants("),
                "the export draws footage trails through the rings");
        String preview = read("app/src/main/java/com/fadcam/ui/faditor/compositor/FxPreviewTextureView.java");
        check(preview.contains("new FootageTrailRings(") && preview.contains("FootageTrailPlan.wants(")
                        && preview.contains("footageStage[4], footageStage[5]"),
                "the playing preview draws footage trails through the rings, sized from the source");
    }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return "";
        }
    }

    static void check(boolean ok, String what) {
        assertions++;
        if (!ok) throw new AssertionError(what);
    }
}
