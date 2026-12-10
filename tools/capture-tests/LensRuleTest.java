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

        System.out.println((run - failed) + "/" + run + " lens rule checks passed");
        if (failed > 0) System.exit(1);
    }
}
