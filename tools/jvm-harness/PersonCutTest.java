import com.fadcam.ui.faditor.ai.joybot.AroundPerson;
import com.fadcam.ui.faditor.ai.joybot.PersonCut;
import com.fadcam.ui.faditor.ai.joybot.PersonCut.Person;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** P110 on a made-up photo whose right answer is known: three figures on a busy background, with rough masks. Exit 1 on any failure. */
public final class PersonCutTest {
    private static int pass, fail;
    private static final int W = 640, H = 480, MW = 256, MH = 192;

    private static void check(String what, boolean ok, String detail) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what + ": " + detail); }
    }

    /** A head on a body; the middle one is taller. */
    private static boolean on(int who, double x, double y) {
        double cx = 120 + 200 * who, top = who == 1 ? 70 : 140;
        return Math.hypot(x - cx, y - top - 40) < 40 || (Math.abs(x - cx) < 60 && y > top + 75);
    }

    private static int colour(int who, double y, Random rnd) {
        int[] shirt = {0x2A4FA0, 0xB03030, 0x207040};
        int c = y < (who == 1 ? 145 : 215) ? 0xE0B090 : shirt[who], out = 0xFF;
        for (int k = 16; k >= 0; k -= 8) out = (out << 8) | Math.max(0, Math.min(255, ((c >> k) & 255) + rnd.nextInt(9) - 4));
        return out;
    }

    private static int[] photo() {
        Random rnd = new Random(3);
        int[] p = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int c = 0xFF000000 | (90 + (x / 37 % 3) * 40 + rnd.nextInt(20)) << 16 | (120 + (y / 23 % 4) * 30 + rnd.nextInt(20)) << 8 | (100 + ((x + y) / 51 % 3) * 45);
            for (int i = 0; i < 3; i++) if (on(i, x, y)) c = colour(i, y, rnd);
            p[y * W + x] = c;
        }
        return p;
    }

    /** What the body model gives: right in the middle, soft, and a few points off at the edge. */
    private static Person rough(int who, int off) {
        float[] m = new float[MW * MH];
        for (int y = 0; y < MH; y++) for (int x = 0; x < MW; x++) {
            int n = 0, in = 0;
            for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++) {
                n++;
                if (on(who, (x + dx + off + 0.5) * W / MW, (y + dy + 0.5) * H / MH)) in++;
            }
            m[y * MW + x] = in / (float) n;
        }
        return new Person(m, MW, MH);
    }

    private static double wrong(int[] cut, int who) {
        int bad = 0;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) if ((cut[y * W + x] >>> 24 >= 128) != on(who, x, y)) bad++;
        return bad / (double) (W * H);
    }

    public static void main(String[] a) {
        int[] src = photo();
        List<Person> found = new ArrayList<>(Arrays.asList(rough(2, 0), rough(0, 0), rough(1, 0), rough(0, 1),
                new Person(new float[MW * MH], MW, MH)));
        List<Person> people = PersonCut.fromTheLeft(found);
        check("three people, the double and the empty one dropped", people.size() == 3, "" + people.size());
        check("in order from the left", people.get(0).left < people.get(1).left && people.get(1).left < people.get(2).left, PersonCut.describe(people));
        String said = PersonCut.describe(people);
        check("told by place", said.startsWith("1 at the left (") && said.contains("2 in the middle (") && said.contains("3 at the right ("), said);

        String[] who = {"the left one", "left", "2", "the one in the middle", "right", "third from the left", "first from the right", "the tallest", "everyone", "mom", "", "7", "both of them"};
        int[] want = {0, 0, 1, 1, 2, 2, 2, 1, PersonCut.EVERYONE, PersonCut.UNCLEAR, PersonCut.UNCLEAR, PersonCut.UNCLEAR, PersonCut.EVERYONE};
        for (int i = 0; i < who.length; i++) check("who: " + who[i], PersonCut.pick(who[i], people) == want[i], "" + PersonCut.pick(who[i], people));
        check("one person needs no words", PersonCut.pick(null, people.subList(0, 1)) == 0, "");
        check("nobody is nobody", PersonCut.pick("left", new ArrayList<>()) == PersonCut.UNCLEAR, "");

        for (int i = 0; i < 3; i++) {
            int[] cut = PersonCut.cut(src, W, H, people.get(i), people);
            double off = wrong(cut, i);
            check("person " + (i + 1) + " is cut along their own edge", off < 0.006, "wrong on " + off);
            int mid = 400 * W + 120 + 200 * i;
            check("person " + (i + 1) + " keeps their colours", cut[mid] == src[mid], Integer.toHexString(cut[mid]) + " " + Integer.toHexString(src[mid]));
            check("the corner is see-through", cut[0] == 0, Integer.toHexString(cut[0]));
        }
        int[] all = PersonCut.cut(src, W, H, PersonCut.together(people), new ArrayList<>());
        boolean every = true;
        for (int i = 0; i < 3; i++) every &= all[400 * W + 120 + 200 * i] >>> 24 == 255;
        check("everyone at once", every && all[0] == 0, "");

        // A mask three points off at the edge is brought back to the photo's own edge.
        Person shifted = rough(1, 3);
        double before = 0;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) if ((shifted.mask[(y * MH / H) * MW + x * MW / W] >= 0.5f) != on(1, x, y)) before++;
        before /= W * H;
        double after = wrong(PersonCut.cut(src, W, H, shifted, new ArrayList<>()), 1);
        check("a mask that is off finds the edge", after < before * 0.6, "wrong " + before + " -> " + after);

        // Found in a part of the photo, laid back over the whole of it.
        List<int[]> parts = PersonCut.parts(W, H);
        boolean inside = true, covered = true;
        for (int[] p : parts) inside &= p[0] >= 0 && p[1] > 0 && p[0] + p[1] <= W;
        for (int i = 1; i < 3; i++) covered &= parts.get(i)[0] == (i == 1 ? 0 : W - parts.get(i)[1]);
        check("looks at the whole photo first, then at parts inside it", parts.size() == 7 && parts.get(0)[1] == W && inside && covered, "" + parts.size());
        int px = MW / 2, pw = MW / 2;
        float[] part = new float[pw * MH];
        Person third = people.get(2);
        for (int y = 0; y < MH; y++) System.arraycopy(third.mask, y * MW + px, part, y * pw, pw);
        Person back2 = PersonCut.placed(part, pw, MH, px, pw, MW, MH);
        List<Person> once = PersonCut.fromTheLeft(Arrays.asList(third, back2));
        check("a person found again in a part is the same person", once.size() == 1 && Math.abs(back2.left - third.left) < 0.01 && Math.abs(back2.share - third.share) < 0.001,
                once.size() + " " + back2.left + " " + third.left);

        // Someone in front: the point belongs to whoever's mask is surer.
        float[] one = new float[MW * MH], two = new float[MW * MH];
        Arrays.fill(one, 0.7f);
        for (int i = 0; i < two.length; i++) two[i] = i % MW > MW / 2 ? 1f : 0f;
        int[] flat = new int[W * H];
        Arrays.fill(flat, 0xFF808080);
        Person back = new Person(one, MW, MH), front = new Person(two, MW, MH);
        int[] behind = PersonCut.cut(flat, W, H, back, Arrays.asList(back, front));
        check("the one behind does not take the one in front", behind[H / 2 * W + 30] >>> 24 > 200 && behind[H / 2 * W + W - 30] >>> 24 < 40,
                (behind[H / 2 * W + 30] >>> 24) + " " + (behind[H / 2 * W + W - 30] >>> 24));

        // The hearts and stars.
        Person mom = people.get(1);
        List<AroundPerson.Mark> marks = AroundPerson.place(mom, people, W, H, true, true, null);
        int hearts = 0, onHer = 0, out = 0, touching = 0;
        for (int i = 0; i < marks.size(); i++) {
            AroundPerson.Mark m = marks.get(i);
            double x = m.x * H, y = m.y * H, r = m.r * H;
            if (m.heart) hearts++;
            if (x < r || y < r || x > W - r || y > H - r) out++;
            for (int k = 0; k < 72; k++) if (on(1, x + r * Math.cos(k * Math.PI / 36), y + r * Math.sin(k * Math.PI / 36))) { onHer++; break; }
            for (int j = 0; j < i; j++) if (Math.hypot(m.x - marks.get(j).x, m.y - marks.get(j).y) < m.r + marks.get(j).r) touching++;
        }
        check("plenty of them, of both kinds", marks.size() >= 18 && hearts >= 8 && marks.size() - hearts >= 8, marks.size() + ", hearts " + hearts);
        check("none on her, none over the edge, none touching", onHer == 0 && out == 0 && touching == 0, onHer + " " + out + " " + touching);
        int onOthers = 0;
        for (AroundPerson.Mark m : marks) for (int k = 0; k < 72; k++) {
            double x = m.x * H + m.r * H * Math.cos(k * Math.PI / 36), y = m.y * H + m.r * H * Math.sin(k * Math.PI / 36);
            if (on(0, x, y) || on(2, x, y)) { onOthers++; break; }
        }
        check("none on the two beside her", onOthers == 0, onOthers + "");
        // A crowd: she stands between two who leave no room; the marks may lie on their clothes, never on their faces.
        float[] tight = new float[MW * MH], her = new float[MW * MH];
        for (int y = MH / 5; y < MH; y++) for (int x = 0; x < MW; x++) (x > MW * 2 / 5 && x < MW * 3 / 5 ? her : tight)[y * MW + x] = 1f;
        Person crowd = new Person(tight, MW, MH), she = new Person(her, MW, MH);
        List<AroundPerson.Mark> squeezed = AroundPerson.place(she, Arrays.asList(crowd, she), W, H, true, true, null);
        int faces = 0;
        for (AroundPerson.Mark m : squeezed) if (m.y + m.r > 0.2 && m.y - m.r < 0.2 + 0.8 * 0.22 && (m.x * H < W * 0.4 || m.x * H > W * 0.6)) faces++;
        check("in a crowd still drawn, off the faces", squeezed.size() >= 14 && faces == 0, squeezed.size() + " marks, on faces " + faces);
        boolean left = false, right = false, above = false;
        for (AroundPerson.Mark m : marks) { left |= m.x * H < 250; right |= m.x * H > 390; above |= m.y * H < 70; }
        check("on both sides and above", left && right && above, left + " " + right + " " + above);
        String svg = AroundPerson.svg(marks, W, H);
        check("one path each", svg.split("<path").length - 1 == marks.size() && svg.contains("viewBox=\"0 0 640 480\"") && !svg.contains("NaN"), svg.substring(0, 80));
        check("the same photo, the same drawing", svg.equals(AroundPerson.svg(AroundPerson.place(mom, people, W, H, true, true, null), W, H)), "");
        List<AroundPerson.Mark> blue = AroundPerson.place(mom, people, W, H, true, false, 0x3366FF);
        boolean only = !blue.isEmpty();
        for (AroundPerson.Mark m : blue) only &= m.heart && m.colour == 0x3366FF;
        check("only hearts, in the asked colour", only, "");
        float[] whole = new float[MW * MH];
        Arrays.fill(whole, 1f);
        check("no room, no marks", AroundPerson.place(new Person(whole, MW, MH), new ArrayList<>(), W, H, true, true, null).isEmpty(), "");

        if (a.length > 1) try (java.io.PrintWriter o = new java.io.PrintWriter(a[1])) { o.print(svg); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        if (a.length > 0) save(a[0], src, PersonCut.cut(src, W, H, mom, people));
        System.out.println("PersonCutTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void save(String to, int[] src, int[] cut) {
        java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(W * 2, H, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        b.setRGB(0, 0, W, H, src, 0, W);
        b.setRGB(W, 0, W, H, cut, 0, W);
        try {
            javax.imageio.ImageIO.write(b, "png", new java.io.File(to));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
