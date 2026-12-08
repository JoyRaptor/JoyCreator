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
        skippedFramesLeaveNoHole();
        bothHostsKeepTheirFramesByOneRule();
        everyPlanHasWeight();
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
        check(weight(g, 2, true) <= 3.001 * weight(g, 0, true),
                "the frame after the jump stands for at most the longest gap the flow pairs: " + g.taps());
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

    /**
     * 12-07: the playing preview skips frames when it is busy (the cloud emulator drew 1.8 s for
     * a 1.2 s request). A frame kept after a skipped one covers both frames' time, so it weighs
     * twice, and the trail still reaches as far back.
     */
    static void skippedFramesLeaveNoHole() {
        long[] gappy = {C - P, C - 3 * P, C - 4 * P, C - 5 * P, C - 6 * P, C - 7 * P, C - 8 * P};
        var p = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 100), C, P, gappy, 16, MotionBreaks.none());
        check(Math.abs(sum(p) - 1) < 1e-9, "weights still add to 1: " + sum(p));
        check(Math.abs(weight(p, 1, true) - 2 * weight(p, 0, true)) < 1e-9,
                "the frame after a skipped one covers two frames, so weighs twice: " + p.taps());
        check(Math.abs(weight(p, 0, true) - 1.0 / 8) < 1e-9,
                "every frame's share is the time it covers out of eight frames: " + p.taps());
        check(p.oldestAge() == 6, "the trail reaches as far back as with no skipped frame: " + p.oldestAge());
        var even = FootageTrailPlan.of(trail(8, 0, Look.SMEAR, 4, 100), C, P, history(20), 16, MotionBreaks.none());
        check(Math.abs(weight(even, 3, true) - 1.0 / 8) < 1e-9, "with no skipped frame nothing changes");
        check(FootageTrailPlan.smearPeriodUs(C - 3 * P, C, 1.0) == 3 * P,
                "a frame's own smear is gathered over the time since the frame drawn before it");
        check(FootageTrailPlan.smearPeriodUs(C - 2 * P, C, 2.0) == P, "at double speed, half the editor time");
        check(FootageTrailPlan.smearPeriodUs(Long.MIN_VALUE, C, 1.0) == 0
                && FootageTrailPlan.smearPeriodUs(C, C, 1.0) == 0, "no frame before: nothing to gather");
    }

    /**
     * 12-07 cloud emulator: one preview frame got an empty sum ("Empty trail"), and the exception
     * turned the preview's whole quality route off, so it drew a one-frame blur from then on.
     * Every plan must have weight, whatever the history.
     */
    static void everyPlanHasWeight() {
        long[][] histories = {
            {}, {C - P}, {C - 500_000}, {C - 4_000_000, C - 4_033_333}, history(40),
            {C - 101_000, C - 202_000, C - 303_000}, {C + P}, {C - 1}, {C}
        };
        long[] fences = {Long.MIN_VALUE, C, C - 1, C - P / 4, C - P / 2, C - P, C - 3 * P};
        long[] periods = {1, P / 3, P, 2 * P, 400_000};
        int plans = 0;
        for (Look look : Look.values()) for (int frames : new int[]{2, 3, 8, 32})
            for (int fade : new int[]{0, 60, 100}) for (long[] h : histories) for (long f : fences)
                for (long period : periods) {
                    var breaks = f == Long.MIN_VALUE ? MotionBreaks.none() : new MotionBreaks.Builder().add(f).build();
                    var p = FootageTrailPlan.of(trail(frames, fade, look, 4, 100), C, period, h, 16, breaks);
                    double total = sum(p);
                    if (!(total > 0.999 && total < 1.001)) {
                        check(false, "no weight: " + look + " " + frames + " fade " + fade + " period " + period
                                + " fence " + f + " history " + java.util.Arrays.toString(h) + ": " + p.taps());
                    }
                    plans++;
                }
        check(plans > 1000, "checked " + plans + " plans");
        long[] stall = {C - 400_000, C - 433_333, C - 466_666};
        var s = FootageTrailPlan.of(trail(16, 0, Look.SMEAR, 4, 100), C, P, stall, 16, MotionBreaks.none());
        check(Math.abs(sum(s) - 1) < 1e-9 && weight(s, 0, true) > 0,
                "after a long stall this frame still draws (its smear stands for at most 100 ms): " + s.taps());
    }

    /** One rule ends the earlier frames in both hosts: time running backwards, never a gap. */
    static void bothHostsKeepTheirFramesByOneRule() {
        check(FootageTrailPlan.keeps(C - P, C), "the next frame follows on");
        check(FootageTrailPlan.keeps(C - 500_000, C), "a gap does not end the trail: the plan picks frames by time");
        check(!FootageTrailPlan.keeps(C, C - P), "time running backwards (a seek back, a loop) ends it");
        check(!FootageTrailPlan.keeps(C, C), "the same frame again is not a later one");
        check(FootageTrailPlan.keeps(Long.MIN_VALUE, C), "nothing kept yet");
        String export = read("app/src/main/java/com/fadcam/ui/faditor/export/HighFootageExportEffect.java");
        check(export.contains("FootageTrailPlan.keeps(") && export.contains("FootageTrailPlan.smearPeriodUs("),
                "the export ends its trail and steps its frames by the plan's rule");
        String preview = read("app/src/main/java/com/fadcam/ui/faditor/compositor/FxPreviewTextureView.java");
        check(preview.contains("FootageTrailPlan.keeps(") && preview.contains("FootageTrailPlan.smearPeriodUs("),
                "the playing preview ends its trail and gathers its frames by the plan's rule");
        int history = preview.indexOf("private void clearHighFootageHistory() {");
        int end = history < 0 ? -1 : preview.indexOf("}", history);
        check(history > 0 && !preview.substring(history, end).contains("clearFootageTrail"),
                "dropping the one-frame route's history (a late flow) keeps the trail");
        int jump = preview.indexOf("pts - newestFootagePts > FAST_FOOTAGE_MAX_GAP_US");
        int after = jump < 0 ? -1 : preview.indexOf("highFootageGeometry = source;", jump);
        check(jump > 0 && after > jump && !preview.substring(jump, after).contains("clearFootageTrail"),
                "a gap the flow cannot pair, or a late flow, does not end the trail (the export's never does)");
        int paused = preview.indexOf("if (pause.paused()) {");
        int restCall = paused < 0 ? -1 : preview.indexOf("drawRestingTrail(", paused);
        int oneFrame = paused < 0 ? -1 : preview.indexOf("drawPausedHighFootage(", paused);
        check(paused > 0 && restCall > paused && restCall < oneFrame,
                "paused where the trail last drew, the preview draws that trail again before any one-frame blur");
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
