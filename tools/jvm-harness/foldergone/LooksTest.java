package cc.joycreator.foldergone;

import static cc.joycreator.foldergone.Rig.check;

/** When the app looks for what is gone from the folder: at the front, whatever the screen, and not behind. */
public class LooksTest {

    public static void main(String[] a) {
        long wait = GonePass.STILL_MS;
        Looks l = new Looks();
        check("nothing before the app is in front", !l.isDue(1_000), "");
        long in = l.front(1_000);
        check("a look is due soon after it comes to the front, on any screen", in == Looks.AFTER_MS, in);
        check("not at once", !l.isDue(1_001), "");
        check("then", l.isDue(1_000 + in), "");
        check("one pass, not two", !l.isDue(1_000 + in + 1), "");
        long t = 10_000;
        long next = l.looked(wait, t);
        check("something is missing: again when the wait is over", next > wait && next < wait + 5_000, next);
        check("not before the wait is over", !l.isDue(t + wait - 1), "");
        check("and then without anybody opening the lobby", l.isDue(t + next), "");
        t += next;
        check("nothing missing: no look for nothing", l.looked(-1, t) == -1 && !l.isDue(t + 10 * wait), "");

        l.behind();
        in = l.front(t + 2_000);
        check("away for a moment: the last look still counts", in == Looks.APART_MS - 2_000, in);
        check("behind the app does not look", !gone(l, t), "");
        in = l.front(t + 9 * wait);
        check("back after a long time: soon", in == Looks.AFTER_MS, in);
        long lobby = l.looked(-1, t + 9 * wait + 1_000);
        check("the lobby has just looked: that was the one", lobby == -1 && !l.isDue(t + 9 * wait + in), lobby);
        l.behind();
        check("a look that ends behind the app promises none", l.looked(wait, t + 10 * wait) == -1, "");

        System.out.println("Looks: " + Rig.passed + " passed, " + Rig.failed + " failed");
        if (Rig.failed > 0) System.exit(1);
    }

    private static boolean gone(Looks l, long t) {
        l.behind();
        return l.isDue(t + 5 * Looks.APART_MS);
    }
}
