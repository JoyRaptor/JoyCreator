import com.fadcam.ui.faditor.ai.joybot.BeforeAfter;
import com.fadcam.ui.faditor.ai.joybot.ProjectFacts;

/** BOT-4 M6: before/after thumbnails on a result card. Run: bash tools/jvm-harness/run-beforeafter.sh */
public class BeforeAfterTest {
    static int pass = 0, fail = 0;
    static void eq(String what, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   want=" + want + " got=" + got); }
    }
    static ProjectFacts facts(long total) { ProjectFacts f = new ProjectFacts(); f.totalMs = total; return f; }
    static ProjectFacts.ClipFacts clip(String id) { ProjectFacts.ClipFacts c = new ProjectFacts.ClipFacts(); c.id = id; return c; }

    public static void main(String[] a) {
        ProjectFacts b = facts(60000), x = facts(60000);
        eq("nothing changed: no pictures", false, BeforeAfter.visible(b, x));
        x = facts(60000); x.visualizers = 1;
        eq("a visualizer is seen", true, BeforeAfter.visible(b, x));
        x = facts(60000); x.textOverlays = 1;
        eq("a text layer is seen", true, BeforeAfter.visible(b, x));
        x = facts(60000); x.transitions = 2;
        eq("a transition is seen", true, BeforeAfter.visible(b, x));
        x = facts(60000); x.titleAtStart = true;
        eq("a title is seen", true, BeforeAfter.visible(b, x));
        x = facts(60000); x.canvasPreset = "9:16";
        eq("a canvas change is seen", true, BeforeAfter.visible(b, x));
        ProjectFacts bc = facts(60000); bc.spine.add(clip("a"));
        x = facts(60000); ProjectFacts.ClipFacts c = clip("a"); c.captionsOn = true; x.spine.add(c);
        eq("captions switched on are seen", true, BeforeAfter.visible(bc, x));
        x = facts(60000); c = clip("a"); c.hasTranscript = true; c.words = 300; x.spine.add(c);
        eq("a transcript alone is not seen", false, BeforeAfter.visible(bc, x));
        x = facts(60000); c = clip("a"); x.spine.add(c); x.audio.add(clip("m"));
        eq("sound alone is not seen", false, BeforeAfter.visible(bc, x));
        x = facts(40000); x.spine.add(clip("a"));
        eq("a cut is not one frame's difference", false, BeforeAfter.visible(bc, x));

        eq("a new thing at 12 s: its first moment", 12300L, BeforeAfter.momentMs(12000L, facts(60000)));
        eq("a new thing at 0: just after the start", 300L, BeforeAfter.momentMs(0L, facts(60000)));
        eq("past the end: clamped to the last frame", 59999L, BeforeAfter.momentMs(59900L, facts(60000)));
        eq("unknown place: the middle", 30000L, BeforeAfter.momentMs(null, facts(60000)));
        eq("an empty video: the start", 0L, BeforeAfter.momentMs(null, facts(0)));
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
