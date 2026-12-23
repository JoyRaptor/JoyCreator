package cc.joycreator.textlab;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** How a line is cut into pieces, how fine a piece is drawn, and an emoji's silhouette ({@link TlRuns}), on the JVM. */
public final class TlRunsTest {

    private static int bad;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    private static String cp(int... c) {
        StringBuilder b = new StringBuilder();
        for (int x : c) b.appendCodePoint(x);
        return b.toString();
    }

    private static String many(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    public static void main(String[] a) {
        check(TlRuns.of("AV To!").equals(Arrays.asList("A", "V", " ", "T", "o", "!")), "plain words: one piece a letter, as before");
        check(TlRuns.of(cp(0xC9, 0x416, 0x3A9, 0x65E5, 0x672C)).size() == 5, "accented, Cyrillic, Greek and Japanese letters: one piece each");
        check(TlRuns.of("").isEmpty(), "no letters: no pieces");
        String hebrew = cp(0x5E9, 0x5DC, 0x5D5, 0x5DD), arabic = cp(0x633, 0x644, 0x627, 0x645);
        check(TlRuns.of(hebrew).equals(Arrays.asList(hebrew)), "Hebrew: the line is one piece");
        check(TlRuns.of("Hi " + arabic).size() == 1, "Arabic among Latin letters: the line is one piece");
        check(TlRuns.of(cp(0x928, 0x92E, 0x938, 0x94D, 0x924, 0x947)).size() == 1, "Hindi: one piece");
        check(TlRuns.of(cp(0xE2A, 0xE27, 0xE31, 0xE2A)).size() == 1, "Thai: one piece");
        check(TlRuns.of("e" + cp(0x301) + "a").equals(Arrays.asList("e" + cp(0x301), "a")), "a loose accent stays with its letter");
        String family = cp(0x1F468, 0x200D, 0x1F469, 0x200D, 0x1F467), wave = cp(0x1F44B, 0x1F3FD), heart = cp(0x2764, 0xFE0F);
        check(TlRuns.of("A" + family + wave + heart).equals(Arrays.asList("A", family, wave, heart)), "a joined emoji, a skin tone, a heart: one piece each");
        String fr = cp(0x1F1EB, 0x1F1F7), jp = cp(0x1F1EF, 0x1F1F5);
        check(TlRuns.of(fr + jp).equals(Arrays.asList(fr, jp)), "two flags are two pieces");
        check(TlRuns.of(many("a", TlRuns.LONG)).size() == TlRuns.LONG, "a line at the limit: still letter by letter");
        check(TlRuns.of(many("a", TlRuns.LONG + 1)).size() == 1, "a longer line: one piece");
        check(TlRuns.blank(" \t" + cp(0x200D, 0xFE0F, 0xA0)) && !TlRuns.blank(" x") && !TlRuns.blank(cp(0x1F600)), "what counts as nothing to see");
        check(TlRuns.mayBeEmoji(cp(0x1F600)) && TlRuns.mayBeEmoji(heart) && !TlRuns.mayBeEmoji("ABC 123 " + hebrew), "what may be an emoji");

        check(TlRuns.pieceEm(3) == TlShape.GLYPH_EM, "a letter: as fine as before");
        boolean fits = true;
        for (double em = 0.5; em < 400; em *= 1.07) fits &= em * TlRuns.pieceEm(em) <= TlRuns.MAX_SIDE;
        check(fits, "a piece of any width fits a phone's largest picture");

        // a face: yellow, black eyes, a clear corner
        int y = 0xFFFFCC33, k = 0xFF332200;
        int[] face = TlRuns.emojiCoverage(new int[]{0, y, y, y, k, y, k, y, y});
        check(face[0] == 0 && face[1] == 255 && face[4] == 0 && face[6] == 0, "an emoji face: solid, its eyes open, its outside clear");
        int[] dark = TlRuns.emojiCoverage(new int[]{0, 0xFF101010, 0xFF101010, 0xFF181818});
        check(dark[1] == 255 && dark[3] == 255, "a black emoji is solid, not a blank");
        check(TlRuns.emojiCoverage(new int[]{0, 0}).length == 2, "nothing drawn: nothing");

        // a letter, a gap, a face, a dark face with a light rim, in black ink and in white
        int ink = 0xFF000000, v = 0xFFFFFFFF, d = 0xFF202020;
        int[] line = TlRuns.lineCoverage(new int[]{ink, 0, y, k, y, y, 0, d, d, d}, new int[]{v, 0, y, k, y, y, 0, d, d, d}, 10);
        check(line[0] == 255 && line[1] == 0, "among letters: a letter is solid, a gap clear");
        check(line[2] == 255 && line[3] == 0 && line[4] == 255, "among letters: an emoji keeps its face");
        check(line[7] == 255 && line[8] == 255, "among letters: each emoji is judged by itself");

        Random r = new Random(5);
        List<double[]> breaks = new ArrayList<>();
        for (int i = 0; i < 40; i++) breaks.add(new double[]{r.nextDouble() * 9, r.nextDouble()});
        int w = 180, h = 20;
        double em = 20;
        float[] got = new float[w * h * 2];
        TlRuns.nearest(breaks, w, h, em, got);
        boolean same = true;
        for (int i = 0; i < w * h; i++) {
            double best = 9;
            for (double[] b : breaks) best = Math.min(best, Math.hypot((i % w + 0.5) / em - b[0], (i / w + 0.5) / em - b[1]));
            same &= Math.abs(best - got[i * 2 + 1]) < 1e-5;
        }
        check(same, "the nearest break is the one a plain search finds");
        float[] none = new float[8];
        TlRuns.nearest(new ArrayList<>(), 2, 2, em, none);
        check(none[1] == 9f, "no breaks: far away");

        // the outline maths at another fineness gives the same shape, in em
        int side = 160;
        int[] disc = new int[side * side];
        for (int i = 0; i < disc.length; i++) disc[i] = Math.hypot(i % side - 79.5, i / side - 79.5) < 40 ? 255 : 0;
        float[] full = TlShape.distanceFromCoverage(disc, side, side), half = TlShape.distanceFromCoverage(disc, side, side, TlShape.GLYPH_EM / 2.0);
        int mid = 40 * 80 + 24;
        check(Math.abs(half[mid] - 2 * full[mid]) < 1e-5, "distances are in em, whatever the fineness");
        double[][] p1 = TlShape.pointsOf(full, 80, 80, 0.6), p2 = TlShape.pointsOf(half, 80, 80, 0.6, TlShape.GLYPH_EM / 2.0);
        check(p1[0].length == p2[0].length && p1[0].length > 0 && Math.abs(p2[0][0] - 2 * p1[0][0]) < 1e-9, "edge points likewise");

        System.out.println(bad == 0 ? "TlRunsTest: all good" : "TlRunsTest: " + bad + " FAILED");
        if (bad > 0) System.exit(1);
    }
}
