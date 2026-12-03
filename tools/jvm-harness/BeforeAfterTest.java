import com.fadcam.ui.faditor.ai.joybot.BeforeAfter;
import com.fadcam.ui.faditor.ai.joybot.ProjectFacts;

/** Before/after thumbnails on a result card (BOT-4 M6): which moment to show, and when to show nothing. */
public class BeforeAfterTest {
    static int fails = 0, passes = 0;
    static void check(boolean c, String n) { System.out.println((c ? "PASS  " : "FAIL  ") + n); if (c) passes++; else fails++; }

    static ProjectFacts.ClipFacts clip(String id, long start, long dur) {
        ProjectFacts.ClipFacts c = new ProjectFacts.ClipFacts();
        c.id = id; c.startMs = start; c.durationMs = dur; return c;
    }
    static ProjectFacts facts(long... durs) {
        ProjectFacts f = new ProjectFacts();
        long t = 0;
        for (int i = 0; i < durs.length; i++) { f.spine.add(clip("c" + i, t, durs[i])); t += durs[i]; }
        f.totalMs = t;
        return f;
    }

    public static void main(String[] a) {
        // Nothing visible changed (only a transcript): no thumbnails.
        ProjectFacts b = facts(10000, 20000), x = facts(10000, 20000);
        x.spine.get(0).hasTranscript = true;
        check(BeforeAfter.plan(b, x) == null, "a transcript alone shows no thumbnails");
        check(BeforeAfter.plan(b, b) == null, "no change shows none");

        // A clip appended: the new clip's start, after; the same moment (clamped) before.
        x = facts(10000, 20000, 5000);
        BeforeAfter.Plan p = BeforeAfter.plan(b, x);
        check(p != null && p.afterMs == 30000 && p.beforeMs == 29999, "an added clip shows where it starts (after), last frame before");
        check(p != null && p.label.equals("At 0:30"), "label names the moment: " + (p == null ? null : p.label));

        // The middle clip cut shorter: the clip that changed, at its start.
        x = facts(10000, 12000);
        p = BeforeAfter.plan(b, x);
        check(p != null && p.afterMs == 10000 && p.beforeMs == 10000, "a shortened clip shows at its own start");

        // A first clip removed: everything slides; compare at the start.
        x = new ProjectFacts();
        x.spine.add(clip("c1", 0, 20000)); x.totalMs = 20000;
        p = BeforeAfter.plan(b, x);
        check(p != null && p.afterMs == 0 && p.beforeMs == 0, "a removed first clip compares at the start");

        // A trailing clip removed: moment clamps into the shorter video.
        x = facts(10000);
        p = BeforeAfter.plan(b, x);
        check(p != null && p.afterMs == 9999 && p.beforeMs == 10000, "a removed last clip: after clamps to its last frame, before shows the clip");

        // Overlays / title / canvas / transitions: the start.
        x = facts(10000, 20000); x.textOverlays = 1;
        p = BeforeAfter.plan(b, x);
        check(p != null && p.afterMs == 0 && p.beforeMs == 0 && p.label.equals("At the start"), "a text layer shows at the start");
        x = facts(10000, 20000); x.titleAtStart = true;
        check(BeforeAfter.plan(b, x) != null, "a title at the start shows");
        x = facts(10000, 20000); x.canvasPreset = "9:16";
        check(BeforeAfter.plan(b, x) != null, "a canvas change shows");
        x = facts(10000, 20000); x.transitions = 1;
        check(BeforeAfter.plan(b, x) != null, "a transition shows");
        x = facts(10000, 20000); x.spine.get(1).captionsOn = true;
        check(BeforeAfter.plan(b, x) != null, "captions on show");

        // Empty before: nothing to show on the left (-1), the after still shown.
        ProjectFacts e = new ProjectFacts();
        x = facts(8000);
        p = BeforeAfter.plan(e, x);
        check(p != null && p.beforeMs < 0 && p.afterMs == 0, "an empty project before: no 'before' picture");

        // Audio-only projects have no picture at all.
        ProjectFacts ao = new ProjectFacts(); ao.audio.add(clip("a", 0, 5000)); ao.totalMs = 5000;
        ProjectFacts ao2 = new ProjectFacts(); ao2.audio.add(clip("a", 0, 3000)); ao2.totalMs = 3000;
        check(BeforeAfter.plan(ao, ao2) == null, "no picture, no thumbnails");

        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
