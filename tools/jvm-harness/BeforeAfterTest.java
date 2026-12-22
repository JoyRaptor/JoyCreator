import com.fadcam.ui.faditor.ai.joybot.BeforeAfter;
import com.fadcam.ui.faditor.ai.joybot.ProjectFacts;

/** Before/after thumbnails on a result card (BOT-4 M6): which picture is "before" and which is "after". */
public class BeforeAfterTest {
    static int fails = 0;
    static void check(String n, boolean ok) { if (!ok) { fails++; System.out.println("FAIL: " + n); } else System.out.println("ok: " + n); }

    static ProjectFacts.ClipFacts clip(String id, String uri, long in, long start, long dur) {
        ProjectFacts.ClipFacts c = new ProjectFacts.ClipFacts();
        c.id = id; c.sourceUri = uri; c.inMs = in; c.startMs = start; c.durationMs = dur;
        return c;
    }
    static ProjectFacts facts(ProjectFacts.ClipFacts... cs) {
        ProjectFacts f = new ProjectFacts();
        for (ProjectFacts.ClipFacts c : cs) f.spine.add(c);
        return f;
    }

    public static void main(String[] a) {
        // Nothing changed on screen: no strip.
        ProjectFacts same = facts(clip("a", "u1", 0, 0, 5000));
        check("same project has no pair", BeforeAfter.plan(same, facts(clip("a", "u1", 0, 0, 5000))) == null);

        // Trim the start: same clip, later in-point. Both pictures come from the first clip.
        BeforeAfter.Pair p = BeforeAfter.plan(facts(clip("a", "u1", 0, 0, 5000)), facts(clip("a", "u1", 2000, 0, 3000)));
        check("trim gives a pair", p != null && p.before != null && p.after != null);
        check("trim before is old start", p != null && p.before.uri.equals("u1") && p.before.ms == 0);
        check("trim after is new start", p != null && p.after.uri.equals("u1") && p.after.ms == 2000);

        // Clip removed from the middle: at the first changed place, before = removed clip, after = what slid up.
        p = BeforeAfter.plan(
                facts(clip("a", "u1", 0, 0, 4000), clip("b", "u2", 0, 4000, 4000), clip("c", "u3", 100, 8000, 2000)),
                facts(clip("a", "u1", 0, 0, 4000), clip("c", "u3", 100, 4000, 2000)));
        check("delete before shows the removed clip", p != null && p.before != null && p.before.uri.equals("u2"));
        check("delete after shows what took its place", p != null && p.after != null && p.after.uri.equals("u3") && p.after.ms == 100);

        // Clip added at the end: nothing before, the new clip after.
        p = BeforeAfter.plan(facts(clip("a", "u1", 0, 0, 4000)), facts(clip("a", "u1", 0, 0, 4000), clip("n", "u9", 50, 4000, 3000)));
        check("append has no before", p != null && p.before == null);
        check("append after is the new clip", p != null && p.after != null && p.after.uri.equals("u9") && p.after.ms == 50);

        // A cut inside a clip (shorter, same source and in-point): sample after the cut point inside the clip.
        p = BeforeAfter.plan(facts(clip("a", "u1", 0, 0, 6000)), facts(clip("a", "u1", 0, 0, 4000)));
        check("shorter clip with same start still gives a pair", p != null && p.before != null && p.after != null && p.before.ms != p.after.ms);
        check("the before picture is from the part that went", p != null && p.before.ms >= 4000);

        // A clip with no readable source (slide, black spacer): no picture to show.
        p = BeforeAfter.plan(facts(clip("a", "", 0, 0, 3000)), facts(clip("a", "", 0, 0, 2000)));
        check("sourceless clips give no pair", p == null);

        // Only the audio changed: no picture strip.
        ProjectFacts b = facts(clip("a", "u1", 0, 0, 5000)); b.audio.add(clip("m", "s1", 0, 0, 5000));
        ProjectFacts c = facts(clip("a", "u1", 0, 0, 5000)); c.audio.add(clip("m", "s1", 1000, 0, 4000));
        check("audio-only change has no pair", BeforeAfter.plan(b, c) == null);

        // W1-P072: trim by split + delete. A split gives both halves NEW ids (Clip copy), so ids must not decide.
        p = BeforeAfter.plan(facts(clip("a", "u1", 0, 0, 10000)), facts(clip("x", "u1", 0, 0, 4000)));
        check("split + delete of a video gives a pair", p != null && p.before != null && p.after != null && p.before.ms != p.after.ms);
        check("its before picture is from the part that went", p != null && p.before.ms >= 4000);

        // A split alone changes nothing on screen: no strip.
        p = BeforeAfter.plan(facts(clip("a", "u1", 0, 0, 10000)), facts(clip("x", "u1", 0, 0, 4000), clip("y", "u1", 4000, 4000, 6000)));
        check("a split alone has no pair", p == null);

        // A still picture trimmed: the same picture on both sides is no news.
        ProjectFacts.ClipFacts s0 = clip("a", "i1", 0, 0, 10000), s1 = clip("x", "i1", 0, 0, 4000);
        s0.still = true; s1.still = true;
        check("a trimmed still picture has no pair", BeforeAfter.plan(facts(s0), facts(s1)) == null);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
