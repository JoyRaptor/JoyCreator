import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Kind;
import com.fadcam.ui.capture.LensRule.Lens;

import java.util.Arrays;
import java.util.List;

/** The Capture lens row's rules. Each check names what the owner would see go wrong. */
public final class LensRuleTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    private static String kinds(List<Lens> row) {
        StringBuilder b = new StringBuilder();
        for (Lens l : row) b.append(b.length() > 0 ? "," : "").append(l.kind);
        return b.toString();
    }

    private static String ids(List<Lens> row) {
        StringBuilder b = new StringBuilder();
        for (Lens l : row) b.append(b.length() > 0 ? "," : "").append(l.id);
        return b.toString();
    }

    public static void main(String[] a) {
        int B = LensRule.FACING_BACK, F = LensRule.FACING_FRONT;
        // A Note 20-like phone: main 0, front 1, ultra 2, tele 3, a second front 4 (sensor diagonals in mm).
        List<Lens> raw = Arrays.asList(
                new Lens("0", B, 5.4f, 9.0f),     // 26 mm eq
                new Lens("1", F, 2.9f, 5.4f),
                new Lens("2", B, 1.8f, 5.6f),     // 13.9 mm eq
                new Lens("3", B, 7.0f, 4.0f),     // 75.7 mm eq
                new Lens("4", F, 2.2f, 4.0f));
        List<Lens> row = LensRule.arrange(raw, "0");
        check(kinds(row).equals("ULTRA,WIDE,TELE,FRONT"), "ultra, wide, tele, then the front: " + kinds(row));
        check(ids(row).equals("2,0,3,1"), "each icon switches to its own camera: " + ids(row));
        check(row.get(row.size() - 1).kind == Kind.FRONT, "the front lens sits last");
        check(LensRule.multiplier(row.get(0)).equals("0.5×"), "ultra-wide reads 0.5x: " + LensRule.multiplier(row.get(0)));
        check(LensRule.multiplier(row.get(1)).equals("1×"), "the main lens reads 1x");
        check(LensRule.multiplier(row.get(2)).equals("3×"), "the tele reads 3x: " + LensRule.multiplier(row.get(2)));
        check(LensRule.multiplier(row.get(3)).isEmpty(), "the front lens has no multiplier");

        // active
        check("0".equals(LensRule.activeId(row, false, "0")), "the saved main lens is lit");
        check("3".equals(LensRule.activeId(row, false, "3")), "the saved tele is lit");
        check("1".equals(LensRule.activeId(row, true, "3")), "front chosen lights the front lens, whatever the back lens");
        check("0".equals(LensRule.activeId(row, false, "9")), "a saved lens the phone no longer has lights the main lens");
        check(LensRule.indexOf(row, LensRule.activeId(row, false, "2")) == 0, "the ultra-wide is lit in the first place");
        check(LensRule.indexOf(row, "1") == 3 && LensRule.indexOf(row, "x") == -1, "index of a missing lens is -1");
        check(LensRule.activeId(Arrays.<Lens>asList(), false, "0") == null, "no lenses, nothing lit");

        // No sensor sizes: fall back on the raw focal length, ultra-wide at or under 4 mm.
        List<Lens> bare = LensRule.arrange(Arrays.asList(
                new Lens("0", B, 4.3f, 0f), new Lens("5", B, 2.2f, 0f), new Lens("6", B, 0f, 0f)), "0");
        check(kinds(bare).equals("ULTRA,WIDE,PLAIN"), "raw focal lengths still place an ultra-wide: " + kinds(bare));
        check(LensRule.kindOf(new Lens("7", B, 3.9f, 0f), false, true, 0f) == Kind.ULTRA,
                "4 mm and under is an ultra-wide, as SharedPreferencesManager guesses");
        check(LensRule.kindOf(new Lens("7", B, 6f, 0f), false, true, 0f) == Kind.PLAIN,
                "an unplaceable lens is a plain camera, not a guess");

        // single back camera, duplicates, no main id
        List<Lens> one = LensRule.arrange(Arrays.asList(new Lens("0", B, 1.5f, 0f), new Lens("1", F, 2f, 0f)), "0");
        check(kinds(one).equals("WIDE,FRONT"), "a phone's only back lens is its ordinary camera, never an ultra-wide");
        List<Lens> twins = LensRule.arrange(Arrays.asList(
                new Lens("0", B, 5.4f, 9.0f), new Lens("21", B, 5.4f, 9.0f), new Lens("2", B, 1.8f, 5.6f)), "0");
        check(ids(twins).equals("2,0"), "a second id for the same glass is shown once, as the main lens: " + ids(twins));
        List<Lens> noMain = LensRule.arrange(Arrays.asList(
                new Lens("5", B, 1.8f, 5.6f), new Lens("6", B, 5.4f, 9.0f)), "0");
        check(kinds(noMain).equals("WIDE,TELE"), "with no lens 0 the first back lens is main: " + kinds(noMain));
        check(!LensRule.worthShowing(LensRule.arrange(Arrays.asList(new Lens("0", B, 5f, 0f)), "0")),
                "one lens, no row");
        check(LensRule.worthShowing(one), "back and front make a row");
        List<Lens> frontOnly = LensRule.arrange(Arrays.asList(new Lens("1", F, 2f, 0f), new Lens("0", B, 5f, 0f)), "0");
        check(frontOnly.get(0).kind == Kind.WIDE, "the front lens is last even when the phone lists it first");

        // ── reach: lenses behind a logical camera (PHYSICAL_ONLY) ──
        LensRule.Reach D = LensRule.Reach.DIRECT, P = LensRule.Reach.PHYSICAL_ONLY;
        List<String> listed = Arrays.asList("0", "1", "2");
        check(LensRule.reachOf("2", listed) == D, "a lens with its own id is one the recorder can open");
        check(LensRule.reachOf("5", listed) == P, "a lens only under a logical camera is physical-only");
        check(LensRule.reachOf(null, listed) == P && LensRule.reachOf("0", null) == P, "no id or no list: not reachable");
        check(new Lens("0", B, 5f, 0f).reach == D, "the old four-argument lens is a direct one");

        // A Pixel-like phone: logical 0 (main), front 1; physical 3 = the main glass again, 4 = ultra, 5 = tele.
        List<Lens> logical = LensRule.arrange(Arrays.asList(
                new Lens("0", B, 5.4f, 9.0f),
                new Lens("1", F, 2.9f, 5.4f),
                new Lens("3", B, 5.4f, 9.0f, "0", false),
                new Lens("4", B, 1.8f, 5.6f, "0", false),
                new Lens("5", B, 7.0f, 4.0f, "0", false)), "0");
        check(ids(logical).equals("4,0,5,1"), "physical ultra and tele are listed, the main glass once: " + ids(logical));
        check(kinds(logical).equals("ULTRA,WIDE,TELE,FRONT"), "physical lenses get their kinds: " + kinds(logical));
        check(logical.get(1).reach == D, "the main lens kept is the direct one, not its physical twin");
        check(logical.get(0).reach == P && logical.get(2).reach == P, "the physical ultra and tele stay physical-only");
        check(LensRule.multiplier(logical.get(0)).equals("0.5×"), "a physical ultra still reads 0.5x");

        // A twin listed physical first must still keep the direct one; the same id twice is one lens.
        List<Lens> physFirst = LensRule.arrange(Arrays.asList(
                new Lens("0", B, 5.4f, 9.0f), new Lens("7", B, 1.8f, 5.6f, P), new Lens("2", B, 1.8f, 5.6f)), "0");
        check(ids(physFirst).equals("2,0") && physFirst.get(0).reach == D,
                "a direct ultra wins over a physical twin listed before it: " + ids(physFirst));
        List<Lens> sameId = LensRule.arrange(Arrays.asList(
                new Lens("0", B, 5.4f, 9.0f), new Lens("2", B, 1.8f, 5.6f, P), new Lens("2", B, 1.8f, 5.6f)), "0");
        check(ids(sameId).equals("2,0") && sameId.get(0).reach == D, "one id seen twice is shown once, as direct");
        check("0".equals(LensRule.activeId(logical, false, "9")), "a lost saved lens falls back to the direct main lens");

        // dimmed and tappable (FR1-lens2: a physical lens under a known logical camera opens through it)
        Lens ultraP = logical.get(0), mainD = logical.get(1), teleP = logical.get(2), frontD = logical.get(3);
        check("0".equals(ultraP.parentId) && "0".equals(teleP.parentId) && mainD.parentId == null,
                "arrange keeps each physical lens's logical parent: " + ultraP.parentId + "," + teleP.parentId);
        check(LensRule.canSwitch(ultraP) && LensRule.canSwitch(teleP) && LensRule.canSwitch(mainD),
                "physical ultra and tele switch through their logical camera, like the direct lenses");
        check(!LensRule.dimmed(ultraP, true), "a physical lens is bright when the row is on");
        check(LensRule.dimmed(ultraP, false), "a physical lens is dimmed while a take locks the row");
        Lens noParent = new Lens("8", B, 1.8f, 5.6f, P);
        check(!LensRule.canSwitch(noParent) && LensRule.dimmed(noParent, true),
                "a physical lens with no known parent cannot be opened: dimmed with the hint");
        List<Lens> refused = LensRule.arrange(Arrays.asList(
                new Lens("0", B, 5.4f, 9.0f), new Lens("4", B, 1.8f, 5.6f, "0", true)), "0");
        check(refused.get(0).failed && !LensRule.canSwitch(refused.get(0)) && LensRule.dimmed(refused.get(0), true),
                "a physical lens this phone refused once is dimmed again, never tapped into a failure");
        check(new Lens("1", F, 2f, 0f, "0", false).facing == F && !LensRule.canSwitch(new Lens("9", F, 2f, 0f, "0", false)),
                "only back sub-cameras are routed (the recorder opens the first front camera)");
        check(new Lens("0", B, 5f, 0f).parentId == null && !new Lens("0", B, 5f, 0f).failed,
                "a direct lens has no parent and is never marked refused");
        List<Lens> bubble = LensRule.directOnly(logical);
        check(ids(bubble).equals(ids(logical)) && kinds(bubble).equals(kinds(logical)),
                "the webcam bubble shows the same lenses and kinds: " + ids(bubble));
        check(!LensRule.canSwitch(bubble.get(0)) && LensRule.canSwitch(bubble.get(1)),
                "in the webcam bubble (camera ids only) physical lenses stay dimmed, direct ones switch");
        check(!LensRule.dimmed(mainD, true), "a direct lens is bright when the row is on");
        check(LensRule.dimmed(mainD, false), "a direct lens is dimmed while a take locks the row");
        check(!LensRule.canSwitch(null) && LensRule.dimmed(null, true), "no lens, nothing to switch to");

        // during a take
        check(!LensRule.switchableDuringTake(mainD, new Lens("2", B, 1.8f, 5.6f)), "back to back during a take: refused");
        check(LensRule.switchableDuringTake(mainD, frontD), "back to front during a take goes through the live flip");
        check(LensRule.switchableDuringTake(frontD, teleP), "front to a physical back lens goes through the live flip");
        check(!LensRule.switchableDuringTake(mainD, teleP), "back to a physical back lens during a take: refused");
        check(!LensRule.switchableDuringTake(frontD, refused.get(0)), "never to a refused physical lens");

        // the step a pick takes (pick, nowFront, dual, take, preview)
        Lens ultraD = physFirst.get(0);
        check(LensRule.step(ultraD, false, false, false, true) == LensRule.Step.SAVE_RESTART,
                "back to back with the preview on: save and restart the preview");
        check(LensRule.step(ultraD, false, false, false, false) == LensRule.Step.SAVE,
                "back to back with nothing open: just save it for the next preview or take");
        check(LensRule.step(ultraD, true, false, false, true) == LensRule.Step.SAVE_FLIP_BACK,
                "a back lens from the front: save it, then flip");
        check(LensRule.step(frontD, false, false, false, true) == LensRule.Step.FLIP_FRONT, "the front lens flips");
        check(LensRule.step(frontD, true, false, false, true) == LensRule.Step.NONE, "front when front: nothing");
        check(LensRule.step(ultraD, false, false, true, false) == LensRule.Step.NONE, "back to back mid-take: nothing");
        check(LensRule.step(ultraD, false, true, false, true) == LensRule.Step.NONE, "dual camera chosen: nothing");
        check(LensRule.step(ultraP, false, false, false, true) == LensRule.Step.SAVE_RESTART,
                "a physical lens is saved and the preview restarts on it, like any back lens");
        check(LensRule.step(refused.get(0), false, false, false, true) == LensRule.Step.NONE,
                "a refused physical lens is never saved");

        System.out.println((run - failed) + "/" + run + " lens rule checks passed");
        if (failed > 0) System.exit(1);
    }
}
