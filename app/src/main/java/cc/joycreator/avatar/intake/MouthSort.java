package cc.joycreator.avatar.intake;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which mouth of a sheet fits which sound (P113), told from the drawings alone: how wide and tall each is beside the others, how much
 * dark, teeth and tongue it shows, whether its corners go up. A person (or a Joybot that can see) may name any of them; the rest are
 * sorted round those. One drawing per sound; a sound nothing fits stays empty and the voice falls back on its neighbour, as it does for
 * every mouth in the room. Pure pixels, checked off the phone.
 */
public final class MouthSort {
    /** The room's sounds (SignalMap.SHAPES), the ones a talking mouth cannot do without first. */
    public static final String[] SOUNDS = {"Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "F", "L", "S", "D", "R", "Uh", "Smile", "Surprised"};
    /** The sounds every sheet should have; missing ones are told. */
    public static final List<String> NEEDED = Arrays.asList("Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "F");

    private static final Map<String, String> SAID = new LinkedHashMap<>();

    static {
        String[][] w = {
                {"Neutral", "neutral", "rest", "resting", "closed", "shut", "silent", "still", "idle", "x"},
                {"Aa", "aa", "ah", "a", "open", "ai", "ay"},
                {"Ee", "ee", "e", "eh", "i", "ih"},
                {"Oh", "oh", "o", "aw", "ao"},
                {"W-Oo", "woo", "oo", "w", "ou", "u", "q", "wq", "kiss", "pucker"},
                {"M", "m", "b", "p", "mbp", "bmp", "pbm", "mm"},
                {"F", "f", "v", "fv", "ph"},
                {"L", "l", "th", "la"},
                {"S", "s", "z", "ss", "sh", "ch", "j", "chj", "chsh", "chjsh", "consonants", "grit", "teeth"},
                {"D", "d", "t", "n", "k", "g", "dt", "td", "tdn", "dnt", "cdgk", "etc"},
                {"R", "r", "er", "ur"},
                {"Uh", "uh", "schwa", "um"},
                {"Smile", "smile", "happy", "grin"},
                {"Surprised", "surprised", "surprise", "gasp", "shocked", "wow"}};
        for (String[] r : w) for (int i = 1; i < r.length; i++) SAID.put(r[i], r[0]);
    }

    private MouthSort() {
    }

    /** The room's sound a word means ("ah", "MBP", "rest"), or null. */
    public static String sound(String word) {
        if (word == null) return null;
        StringBuilder b = new StringBuilder();
        for (char c : word.toLowerCase(Locale.ROOT).toCharArray()) if (Character.isLetter(c)) b.append(c);
        return SAID.get(b.toString());
    }

    /** What one drawing looks like. Shares are of its own painted area. */
    public static final class Look {
        /** Width beside the widest mouth of the sheet; height over its width; painted share of its box. */
        public double wide, tall, full;
        public double dark, teeth, tongue;
        /** How much the corners sit above the middle, in its own widths: up is more than nothing, down is less. */
        public double curve;
        /** How much one corner sits above the other, in its own widths: a crooked mouth is no resting one. */
        public double slant;
        /** Its height beside the widest mouth: how far it is open. */
        public double open() {
            return wide * tall;
        }
    }

    public static Look look(SheetCutter.Piece p, int widest) {
        Look l = new Look();
        l.wide = p.w / (double) Math.max(1, widest);
        l.tall = p.h / (double) Math.max(1, p.w);
        int n = 0, dark = 0, teeth = 0, tongue = 0;
        double side = 0, mid = 0, left = 0, right = 0;
        int leftN = 0, rightN = 0;
        int sideN = 0, midN = 0;
        for (int x = 0; x < p.w; x++) {
            boolean edge = x < p.w * 0.12 || x >= p.w * 0.88, middle = x > p.w * 0.4 && x < p.w * 0.6;
            for (int y = 0; y < p.h; y++) {
                int c = p.px[y * p.w + x];
                if ((c >>> 24) < 128) continue;
                n++;
                if (edge) {
                    side += y;
                    sideN++;
                    if (x < p.w / 2) { left += y; leftN++; } else { right += y; rightN++; }
                }
                if (middle) { mid += y; midN++; }
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255, hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
                double sat = hi == 0 ? 0 : (hi - lo) / (double) hi;
                boolean pink = r == hi && r - g > 45 && b >= g * 0.7 && hi > 160;                          // (lips are darker or stronger than a tongue)
                if (pink && sat > 0.28 && sat < 0.76) tongue++;
                else if (hi < 118) dark++;
                else if (hi > 165 && sat < 0.36) teeth++;
            }
        }
        if (n == 0) return l;
        l.full = n / (double) (p.w * p.h);
        l.dark = dark / (double) n;
        l.teeth = teeth / (double) n;
        l.tongue = tongue / (double) n;
        l.curve = sideN == 0 || midN == 0 ? 0 : (mid / midN - side / sideN) / p.w;
        l.slant = leftN == 0 || rightN == 0 ? 0 : Math.abs(left / leftN - right / rightN) / p.w;
        return l;
    }

    private static double off(double v, double lo, double hi) {
        return v < lo ? lo - v : v > hi ? v - hi : 0;
    }

    /** How badly a drawing fits a sound: 0 fits; more than {@link #LIMIT} does not. */
    static double misfit(String sound, Look l) {
        return shape(sound, l) + 2.5 * off(l.slant, 0, 0.06);
    }

    private static double shape(String sound, Look l) {
        double o = l.open(), cu = l.curve;
        switch (sound) {
            case "Neutral": return 3 * off(o, 0, 0.30) + 1.2 * off(l.teeth, 0, 0.15) + 1.5 * off(l.tongue, 0, 0.05) + 4 * off(cu, 0.0, 0.22) + 0.3 * off(cu, 0.08, 0.22) + 0.6 * off(l.wide, 0.5, 1);
            case "M": return 4 * off(o, 0, 0.26) + 1.5 * off(l.teeth, 0, 0.2) + 1.5 * off(l.tongue, 0, 0.02) + 4 * off(cu, -0.05, 0.05) + 0.5 * off(l.wide, 0.5, 1);
            case "Smile": return 2.2 * off(cu, 0.14, 0.5) + 0.8 * off(l.wide, 0.75, 1) + 1.2 * off(l.teeth, 0, 0.4) + 1.2 * off(o, 0.14, 0.72);
            case "Aa": return 2.0 * off(o, 0.55, 1.1) + 1.5 * off(l.dark, 0.25, 1) + 1.0 * off(l.wide, 0.68, 1) + 1.5 * off(l.teeth, 0, 0.3) + 1.6 * off(l.tall, 0.78, 1.15);
            case "Oh": return 1.8 * off(l.tall, 0.92, 1.4) + 1.8 * off(o, 0.45, 1.15) + 1.5 * off(l.teeth, 0, 0.12) + 1.5 * off(Math.abs(cu), 0, 0.06) + 1.0 * off(l.dark, 0.25, 1);
            case "Surprised": return 1.8 * off(l.tall, 1.1, 2) + 1.6 * off(l.wide, 0.3, 0.75) + 1.6 * off(l.teeth, 0, 0.1) + 1.2 * off(o, 0.45, 1.3);
            case "W-Oo": return 1.5 * off(l.wide, 0, 0.62) + 1.8 * off(l.teeth, 0, 0.45) + 1.6 * off(o, 0.12, 0.5) + 3 * off(Math.abs(cu), 0, 0.03) + 1.2 * off(l.tongue, 0, 0.3) + 0.5 * off(l.tall, 0.35, 1.3);
            case "R": return 1.6 * off(l.wide, 0.4, 0.86) + 2.0 * off(o, 0.2, 0.55) + 1.4 * off(l.teeth, 0, 0.25) + 1.8 * off(Math.abs(cu), 0, 0.07) + 1.2 * off(l.tongue, 0, 0.3) + 0.8 * off(l.dark, 0.2, 1);
            case "Uh": return 1.8 * off(o, 0.26, 0.6) + 1.5 * off(l.teeth, 0, 0.2) + 1.2 * off(l.dark, 0.2, 1) + 1.0 * off(cu, -0.12, 0.12) + 0.8 * off(l.wide, 0.5, 0.95);
            case "Ee": return 1.6 * off(l.wide, 0.8, 1) + 1.8 * off(l.teeth, 0.18, 0.62) + 0.9 * off(l.dark, 0.3, 0.8) + 1.4 * off(o, 0.22, 0.6) + 1.0 * off(l.tongue, 0, 0.12) + 1.0 * off(cu, 0.0, 0.3);
            case "S": return 2.4 * off(l.teeth, 0.5, 1) + 1.4 * off(o, 0.12, 0.5) + 1.2 * off(l.tongue, 0, 0.05) + 1.2 * off(l.dark, 0, 0.3);
            case "F": return 2.2 * off(l.teeth, 0.12, 0.46) + 2.2 * off(o, 0.1, 0.4) + 1.5 * off(l.tongue, 0, 0.05) + 4 * off(cu, -0.05, 0.12);
            case "D": return 1.8 * off(l.teeth, 0.1, 0.5) + 1.6 * off(l.tongue, 0.04, 0.3) + 1.4 * off(o, 0.22, 0.62) + 0.6 * off(l.wide, 0.65, 1);
            case "L": return 1.5 * off(cu, -0.05, 0.15) + 2.6 * off(l.tongue, 0.14, 0.5) + 1.4 * off(o, 0.25, 0.65) + 0.8 * off(l.teeth, 0, 0.35) + 0.6 * off(l.wide, 0.65, 1);
            default: return 9;
        }
    }

    /** A fit worse than this is no fit. */
    static final double LIMIT = 0.42;
    /** The needed sounds take a poorer one rather than none. */
    static final double NEED = 0.85;

    /** What came of a sheet: each sound's drawing (its number in the order given, from 0), the drawings left over, the sounds left empty. */
    public static final class Sorted {
        public final Map<String, Integer> of = new LinkedHashMap<>();
        public final List<Integer> spare = new ArrayList<>();
        public final List<String> empty = new ArrayList<>();
        /** Sounds whose drawing is only the nearest there was. */
        public final List<String> unsure = new ArrayList<>();
    }

    /**
     * {@code named}: drawings somebody named (number from 0, the room's sound); they are kept as said. The others go where they fit best,
     * all of them weighed together (the least misfit in all), the needed sounds before the rest.
     */
    static Sorted sort(List<SheetCutter.Piece> pieces, Map<Integer, String> named) {
        int widest = 1;
        List<Integer> ws = new ArrayList<>();
        for (SheetCutter.Piece p : pieces) ws.add(p.w);
        Collections.sort(ws);
        if (!ws.isEmpty()) widest = ws.get(Math.max(0, (int) Math.ceil(ws.size() * 0.9) - 1));       // (one very wide drawing does not make the others small)
        Sorted out = new Sorted();
        boolean[] used = new boolean[pieces.size()];
        Map<String, Integer> got = new LinkedHashMap<>();
        if (named != null) for (Map.Entry<Integer, String> e : named.entrySet()) {
            int i = e.getKey();
            if (i < 0 || i >= pieces.size() || used[i] || got.containsKey(e.getValue())) continue;
            got.put(e.getValue(), i);
            used[i] = true;
        }
        List<Look> looks = new ArrayList<>();
        for (SheetCutter.Piece p : pieces) looks.add(look(p, widest));
        for (int pass = 0; pass < 2; pass++) {
            List<String> want = new ArrayList<>();
            List<Integer> free = new ArrayList<>();
            for (String s : SOUNDS) if (NEEDED.contains(s) == (pass == 0) && !got.containsKey(s)) want.add(s);
            for (int i = 0; i < used.length; i++) if (!used[i]) free.add(i);
            double limit = pass == 0 ? NEED : LIMIT;
            int n = want.size(), m = free.size() + n;                  // (as many empty places as sounds: a sound may go without, at the limit's price)
            double[][] cost = new double[n][m];
            for (int a = 0; a < n; a++)
                for (int b = 0; b < m; b++) {
                    double c = b < free.size() ? misfit(want.get(a), looks.get(free.get(b))) : limit;
                    cost[a][b] = b < free.size() && c > limit ? limit + 5 : c;
                }
            int[] at = cheapest(cost);
            for (int a = 0; a < n; a++) if (at[a] < free.size()) {
                got.put(want.get(a), free.get(at[a]));
                used[free.get(at[a])] = true;
                if (cost[a][at[a]] > LIMIT) out.unsure.add(want.get(a));
            }
        }
        for (String s : SOUNDS) if (got.containsKey(s)) out.of.put(s, got.get(s));
        else out.empty.add(s);
        for (int i = 0; i < used.length; i++) if (!used[i]) out.spare.add(i);
        return out;
    }

    /** The cheapest way to give every row a column of its own (Hungarian; no more rows than columns). */
    static int[] cheapest(double[][] c) {
        int n = c.length, m = n == 0 ? 0 : c[0].length;
        double[] u = new double[n + 1], v = new double[m + 1];
        int[] p = new int[m + 1], way = new int[m + 1];
        for (int i = 1; i <= n; i++) {
            p[0] = i;
            int j0 = 0;
            double[] min = new double[m + 1];
            Arrays.fill(min, 1e18);
            boolean[] seen = new boolean[m + 1];
            do {
                seen[j0] = true;
                int i0 = p[j0], j1 = 0;
                double d = 1e18;
                for (int j = 1; j <= m; j++) if (!seen[j]) {
                    double cur = c[i0 - 1][j - 1] - u[i0] - v[j];
                    if (cur < min[j]) { min[j] = cur; way[j] = j0; }
                    if (min[j] < d) { d = min[j]; j1 = j; }
                }
                for (int j = 0; j <= m; j++) if (seen[j]) { u[p[j]] += d; v[j] -= d; } else min[j] -= d;
                j0 = j1;
            } while (p[j0] != 0);
            do { int j1 = way[j0]; p[j0] = p[j1]; j0 = j1; } while (j0 != 0);
        }
        int[] out = new int[n];
        for (int j = 1; j <= m; j++) if (p[j] > 0) out[p[j] - 1] = j - 1;
        return out;
    }

    /** One mouth cut out: its number on the sheet as a person counts (row by row from 1; an empty cell keeps its number) and its pixels. */
    public static final class Cut {
        public final int n;
        public final SheetCutter.Piece piece;

        Cut(int n, SheetCutter.Piece piece) {
            this.n = n;
            this.piece = piece;
        }
    }

    /** Sorts what {@link #cut} gave, {@code named} by the numbers on the sheet; the answer counts in the list's places (from 0). */
    public static Sorted sortCuts(List<Cut> cuts, Map<Integer, String> named) {
        List<SheetCutter.Piece> p = new ArrayList<>();
        Map<Integer, String> at = new LinkedHashMap<>();
        for (int i = 0; i < cuts.size(); i++) {
            p.add(cuts.get(i).piece);
            String s = named == null ? null : named.get(cuts.get(i).n);
            if (s != null) at.put(i, s);
        }
        return sort(p, at);
    }

    /** The drawings of a sheet, row by row as they are read: an even grid when told, else each drawing found. Empty cells are left out. */
    public static List<Cut> cut(SheetCutter.Sheet s, int across, int down) {
        List<Cut> out = new ArrayList<>();
        if (across > 0 && down > 0) {
            int n = 0;
            for (SheetCutter.Comp c : SheetCutter.cells(s, across, down)) {
                n++;
                SheetCutter.Piece p = SheetCutter.extract(s, c);
                if (p != null && p.w > 3 && p.h > 1) out.add(new Cut(n, p));
            }
            return out;
        }
        List<SheetCutter.Comp> found = new ArrayList<>(s.found);
        int big = 0;
        for (SheetCutter.Comp c : found) big = Math.max(big, c.x1 - c.x0 + 1);
        List<SheetCutter.Comp> keep = new ArrayList<>();
        for (SheetCutter.Comp c : found) if (c.x1 - c.x0 + 1 >= big * 0.16) keep.add(c);              // (specks, and the letters under a mouth)
        Collections.sort(keep, (a, b) -> Integer.compare(a.y0 + a.y1, b.y0 + b.y1));
        List<List<SheetCutter.Comp>> rows = new ArrayList<>();
        for (SheetCutter.Comp c : keep) {
            List<SheetCutter.Comp> row = rows.isEmpty() ? null : rows.get(rows.size() - 1);
            double mid = (c.y0 + c.y1) / 2.0;
            boolean same = false;
            if (row != null) for (SheetCutter.Comp q : row) if (mid <= q.y1 && mid >= q.y0) same = true;
            if (row == null || !same) rows.add(row = new ArrayList<>());
            row.add(c);
        }
        for (List<SheetCutter.Comp> row : rows) {
            Collections.sort(row, (a, b) -> Integer.compare(a.x0, b.x0));
            for (SheetCutter.Comp c : row) {
                SheetCutter.Piece p = SheetCutter.extract(s, c);
                if (p != null) out.add(new Cut(out.size() + 1, p));
            }
        }
        return out;
    }
}
