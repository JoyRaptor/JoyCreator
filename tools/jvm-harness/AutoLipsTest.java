import cc.joycreator.avatar.studio.Acting;
import cc.joycreator.avatar.studio.AutoLips;

/** W1-P003 automatic lip sync: which voice a character follows, and the plan that keeps following it. */
public class AutoLipsTest {
    static int passed = 0, failed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    static AutoLips.Sound s(String id, String label, long start, long len, boolean muted) {
        return new AutoLips.Sound(id, label, start, len, muted);
    }

    public static void main(String[] a) {
        AutoLips.Sound[] all = {
                s("a", "Music", 0, 3000, false),       // 1 s under 2..10 s
                s("b", "Talk", 4000, 20000, false),    // 6 s under
                s("c", "Far", 20000, 5000, false),     // never under
        };
        check("the sound that plays longest under the character", "b".equals(AutoLips.pickVoice(all, 2000, 10000, "Topps's voice")));

        AutoLips.Sound[] own = {s("music", "Music", 0, 60000, false), s("own", "Topps's voice", 3000, 2000, false)};
        check("the character's own voice wins even when shorter", "own".equals(AutoLips.pickVoice(own, 0, 10000, "Topps's voice")));

        AutoLips.Sound[] none = {s("m", "Topps's voice", 0, 10000, true), s("after", "Talk", 10000, 5000, false)};
        check("muted, or starting at the character's end, is never picked", AutoLips.pickVoice(none, 0, 10000, "Topps's voice") == null);
        check("no sounds, no voice", AutoLips.pickVoice(new AutoLips.Sound[0], 0, 10000, null) == null);
        check("an open-ended character still finds its voice",
                "v".equals(AutoLips.pickVoice(new AutoLips.Sound[]{s("v", "", 5000, 4000, false)}, 0, Long.MAX_VALUE, null)));

        Acting.Plan p = AutoLips.lipsFrom(null, "v1");
        Acting.Source src = p.source(AutoLips.SOUND + "v1");
        check("a new plan follows the voice by itself", p.keepAsDriver);
        check("lips ticked on the sound", src != null && src.listen.contains(Acting.Listen.LIPS));
        check("the sound is read fresh", src != null && src.readAt.isEmpty());
        check("sounds only: no face model needed", AutoLips.soundsOnly(p));

        Acting.Plan cur = new Acting.Plan();
        cur.tick("pip1", Acting.Listen.LIPS, true);
        cur.tick("pip1", Acting.Listen.HEAD, true);
        cur.keepAsDriver = true;
        Acting.Plan q = AutoLips.lipsFrom(cur, "v1");
        check("lips move off the video", !q.source("pip1").listen.contains(Acting.Listen.LIPS));
        check("the video's other acting stays", q.source("pip1").listen.contains(Acting.Listen.HEAD));
        check("lips now from the sound", q.source(AutoLips.SOUND + "v1").listen.contains(Acting.Listen.LIPS));
        check("a video still read needs the face model", !AutoLips.soundsOnly(q));
        check("the caller's plan is left alone", cur.source("pip1").listen.contains(Acting.Listen.LIPS));

        // Keep as driver hides and silences its videos; a lip-sync tap must never do that to a video read once.
        Acting.Plan once = new Acting.Plan();
        once.tick("pip1", Acting.Listen.HEAD, true);
        check("never switches a read-once video to Keep as driver", !AutoLips.lipsFrom(once, "v1").keepAsDriver);

        Acting.Plan lipsOnly = new Acting.Plan();
        lipsOnly.tick("pip1", Acting.Listen.LIPS, true);
        Acting.Plan r = AutoLips.lipsFrom(lipsOnly, "v1");
        check("a video left driving nothing is dropped", r.source("pip1") == null);
        check("then it follows the voice by itself", r.keepAsDriver);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
