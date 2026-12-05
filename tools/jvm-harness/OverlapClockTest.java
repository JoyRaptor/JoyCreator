import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.Map;
import java.util.Random;

/**
 * STU-5 choice A, step 1: one rule for clip starts. With Timeline.isClipsOverlapAtTransitions on, clips overlap at a
 * transition by the export's own effective length, so the editor clock IS the file clock (TimeMap takes nothing away,
 * but still reports each blend for the export's head trim). Off, every start and length is exactly as before.
 */
public class OverlapClockTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(long got, long want, String name) { check(got == want, name + "  (got " + got + ", want " + want + ")"); }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    /** The older editor clock, frozen: a plain sum of spans. */
    static long oldStart(Timeline tl, int idx) {
        long t = 0;
        for (int i = 0; i < idx && i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            t += c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
        }
        return t;
    }

    /** 10 s and 8 s with a 1 s blend between, then a 6 s clip. */
    static Timeline three(boolean overlap) {
        Timeline tl = new Timeline();
        tl.addClip(clip(10_000));
        tl.addClip(clip(8_000));
        tl.addClip(clip(6_000));
        tl.addTransition(new Transition(Transition.Type.values()[0], 1_000, 0));
        tl.setClipsOverlapAtTransitions(overlap);
        return tl;
    }

    static Timeline random(Random r, boolean overlap) {
        Timeline tl = new Timeline();
        int n = 1 + r.nextInt(6);
        for (int i = 0; i < n; i++) {
            Clip c = clip(200 + r.nextInt(12_000));
            if (r.nextInt(4) == 0) {
                c.setLoopMode(Clip.LOOP_MODE_NORMAL);
                c.setLoopAfterMs(r.nextInt(3_000));
            }
            tl.addClip(c);
        }
        for (int s = 0; s < n - 1; s++) {
            if (r.nextBoolean()) tl.addTransition(new Transition(Transition.Type.values()[0], 50 + r.nextInt(4_000), s));
        }
        tl.setClipsOverlapAtTransitions(overlap);
        return tl;
    }

    public static void main(String[] args) {
        // 1. Off: the older clock exactly.
        Timeline off = three(false);
        eq(off.getClipStartMs(1), 10_000, "off: clip 2 starts at 10 s");
        eq(off.getClipStartMs(2), 18_000, "off: clip 3 starts at 18 s");
        eq(off.getVideoTrackDurationMs(), 24_000, "off: track 24 s");
        eq(off.getTotalDurationMs(), 24_000, "off: total 24 s");
        TimeMap offMap = TimeMap.of(off);
        eq(offMap.editorToFileMs(20_000), 19_000, "off: the export takes the blend away after the seam");
        eq(offMap.offsetBeforeClip(2), 1_000, "off: clip 3 is 1 s earlier in the file");

        // 2. On: clips overlap by the blend; the project is 1 s shorter.
        Timeline on = three(true);
        eq(on.getClipStartMs(1), 9_000, "on: clip 2 starts 1 s before clip 1 ends");
        eq(on.getClipStartMs(2), 17_000, "on: clip 3 follows clip 2's end");
        eq(on.getVideoTrackDurationMs(), 23_000, "on: track 23 s");
        eq(on.getTotalDurationMs(), 23_000, "on: total 23 s");
        Map<String, Long> starts = on.captureClipStarts();
        eq(starts.get(on.getClip(1).getId()), 9_000, "on: the anchor snapshot uses the overlapped starts");

        // 3. On: TimeMap is the identity (nothing taken away) but still reports the blend for the head trim.
        TimeMap onMap = TimeMap.of(on);
        eq(onMap.editorToFileMs(20_000), 20_000, "on: editor time is file time");
        eq(onMap.offsetBeforeClip(2), 0, "on: nothing before clip 3 to take away");
        eq(onMap.totalSwallowedMs(), 0, "on: the file is as long as the timeline");
        eq(onMap.seamMs(0), 1_000, "on: the blend is still 1 s (export head trim)");
        eq(onMap.headMs(1), 1_000, "on: clip 2's head plays under the blend");
        eq(onMap.clipEditorStartMs(1), 9_000, "on: TimeMap's clip start agrees with the timeline's");
        eq(onMap.clipEditorStartMs(3), 23_000, "on: TimeMap's track end agrees");

        // 4. The blend is the export's clamped number: 3 s asked into a 1.5 s clip gives 1.5 s.
        Timeline clamp = new Timeline();
        clamp.addClip(clip(10_000));
        clamp.addClip(clip(1_500));
        clamp.addTransition(new Transition(Transition.Type.values()[0], 3_000, 0));
        clamp.setClipsOverlapAtTransitions(true);
        eq(clamp.getClipStartMs(1), 8_500, "on: an over-long blend is clamped as the export clamps it");

        // 5. Random timelines: the overlapped editor start of every clip is where the export starts that clip in the
        //    file, and with the flag off nothing moved.
        Random r = new Random(1205);
        int bad = 0, badOff = 0;
        for (int k = 0; k < 4_000; k++) {
            long seed = r.nextLong();
            Timeline a = random(new Random(seed), false);
            Timeline b = random(new Random(seed), true);
            TimeMap am = TimeMap.of(a);
            for (int i = 0; i <= a.getClipCount(); i++) {
                if (i < a.getClipCount() && a.getClipStartMs(i) != oldStart(a, i)) badOff++;
                // where the export starts clip i: its old start less every blend before it (TimeMap folds a clip's
                // first blend onto the blend's end, so editorToFileMs of the start itself lands at the blend's end)
                long want = oldStart(a, i) - am.offsetBeforeClip(i);
                long got = i < b.getClipCount() ? b.getClipStartMs(i) : b.getVideoTrackDurationMs();
                if (got != want) bad++;
            }
            if (a.getVideoTrackDurationMs() != oldStart(a, a.getClipCount())) badOff++;
        }
        eq(badOff, 0, "off: 4000 random timelines keep the older starts and length");
        eq(bad, 0, "on: 4000 random timelines start every clip where the export puts it");

        // 6. The black tail measures the overlapped clips: 10 s + 8 s with a 1 s blend is 17 s; a title to 18 s needs 1 s.
        Timeline tail = new Timeline();
        tail.addClip(clip(10_000));
        tail.addClip(clip(8_000));
        tail.addTransition(new Transition(Transition.Type.values()[0], 1_000, 0));
        tail.setClipsOverlapAtTransitions(true);
        TextOverlayItem title = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        title.setTimeRange(15_000, 18_000);
        tail.addTextOverlay(title);
        eq(SpineTail.plan(tail).neededMs, 1_000, "on: the black tail covers what the overlap uncovered");

        System.out.println("OverlapClockTest: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
