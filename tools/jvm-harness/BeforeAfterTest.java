import com.fadcam.ui.faditor.ai.joybot.BeforeAfter;
import com.fadcam.ui.faditor.ai.joybot.ProjectFacts;

/** Before/after thumbnails on a result card (BOT-4 M6): which moment to show, or none. */
public class BeforeAfterTest {
    static int pass = 0, fail = 0;
    static void eq(String what, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   want=" + want + " got=" + got); }
    }
    static ProjectFacts.ClipFacts clip(String id, long start, long dur) {
        ProjectFacts.ClipFacts c = new ProjectFacts.ClipFacts();
        c.id = id; c.startMs = start; c.durationMs = dur; return c;
    }
    static ProjectFacts base() {
        ProjectFacts f = new ProjectFacts();
        f.spine.add(clip("a", 0, 10000));
        f.spine.add(clip("b", 10000, 10000));
        f.totalMs = 20000;
        return f;
    }
    static ProjectFacts copy(ProjectFacts o) {
        ProjectFacts f = new ProjectFacts();
        for (ProjectFacts.ClipFacts c : o.spine) {
            ProjectFacts.ClipFacts n = clip(c.id, c.startMs, c.durationMs);
            n.slide = c.slide; n.captionsOn = c.captionsOn; n.hasTranscript = c.hasTranscript; f.spine.add(n);
        }
        f.layerStarts.addAll(o.layerStarts); f.seamMs.addAll(o.seamMs);
        f.totalMs = o.totalMs; f.titleAtStart = o.titleAtStart;
        return f;
    }

    public static void main(String[] a) {
        ProjectFacts b = base();

        eq("nothing changed: none", BeforeAfter.NONE, BeforeAfter.pick(b, copy(b)));

        ProjectFacts slide = copy(b);
        slide.spine.add(0, clip("s", 0, 3000)); slide.spine.get(0).slide = true;
        slide.spine.get(1).startMs = 3000; slide.spine.get(2).startMs = 13000; slide.totalMs = 23000;
        eq("new slide: shown a little way in", 700, BeforeAfter.pick(b, slide));

        ProjectFacts shortSlide = copy(b);
        shortSlide.spine.add(clip("s", 20000, 600)); shortSlide.totalMs = 20600;
        eq("new short clip: its middle", 20300, BeforeAfter.pick(b, shortSlide));

        ProjectFacts text = copy(b);
        text.layerStarts.add(5000L);
        eq("new text layer: just after it appears", 5300, BeforeAfter.pick(b, text));

        ProjectFacts text2 = copy(b);
        b.layerStarts.add(5000L); text2.layerStarts.add(5000L); text2.layerStarts.add(8000L);
        eq("two layers, one new: the new one", 8300, BeforeAfter.pick(b, text2));
        b.layerStarts.clear();

        ProjectFacts tr = copy(b);
        tr.seamMs.add(10000L);
        eq("new transition: at its seam", 10000, BeforeAfter.pick(b, tr));

        ProjectFacts title = copy(b);
        title.titleAtStart = true;
        eq("a title now opens the video: half a second in", 500, BeforeAfter.pick(b, title));

        ProjectFacts caps = copy(b);
        caps.spine.get(1).captionsOn = true;
        eq("captions on: a moment into that clip", 11500, BeforeAfter.pick(b, caps));

        ProjectFacts words = copy(b);
        words.spine.get(0).hasTranscript = true;
        eq("transcript only: nothing to see", BeforeAfter.NONE, BeforeAfter.pick(b, words));

        ProjectFacts cut = copy(b);
        cut.spine.get(1).durationMs = 5000; cut.totalMs = 15000;
        eq("a cut shorter: nothing to compare by one frame", BeforeAfter.NONE, BeforeAfter.pick(b, cut));

        ProjectFacts late = copy(b);
        late.layerStarts.add(19900L);
        eq("layer at the very end stays inside the video", 19999, BeforeAfter.pick(b, late));

        ProjectFacts empty = new ProjectFacts();
        eq("empty project after: none", BeforeAfter.NONE, BeforeAfter.pick(b, empty));

        System.out.println(pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }
}
