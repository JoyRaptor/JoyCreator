package cc.joycreator.avatar.intake;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * P113, a sheet of mouths to a talking mouth: which drawing is which mouth shape, guessed from the pixels alone so it works with
 * no AI connected. Each drawing is measured against the widest mouth on the same sheet (how wide, how tall, how much white of
 * teeth, how much pink of tongue), compared with what each shape usually looks like, and every shape goes to the drawing that
 * fits it best (one drawing per shape; drawings left over stay unsorted). The person fixes any drawing with one tap after.
 *
 * <p>The shapes are the room's own mouth shapes ({@code SignalMap.SHAPES}, the names a mouth set's drawings answer to and the
 * voice asks for). Pure Java on ARGB ints, checked on the PC ({@code tools/jvm-harness/MouthSortTest.java}).</p>
 */
public final class MouthSort {
    private MouthSort() {
    }

    /** The room's mouth shapes, in the order the mouth card lists them. */
    public static final String[] SHAPES = {"Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "F", "L", "S", "D", "R", "Uh", "Smile", "Surprised"};

    /**
     * What each shape usually looks like, measured against the widest mouth on the sheet: width, height, height over width, the
     * share of its box that is white teeth, the share that is pink tongue. The voice's own shapes (Neutral, Aa, Ee, Oh, W-Oo, S)
     * and the shut M come first; the rest are rarer and carry less weight in a tie.
     */
    private static final double[][] LOOKS = {
            // w     h     h/w   teeth tongue
            {0.80, 0.20, 0.28, 0.00, 0.00},   // Neutral: a line, a little curved
            {0.75, 0.85, 1.10, 0.02, 0.10},   // Aa: wide open, jaw down
            {1.00, 0.45, 0.45, 0.32, 0.00},   // Ee: wide, teeth showing
            {0.60, 0.75, 1.25, 0.00, 0.00},   // Oh: a tall round opening
            {0.42, 0.45, 1.10, 0.00, 0.00},   // W-Oo: a small round pucker
            {0.70, 0.11, 0.16, 0.00, 0.00},   // M: lips pressed flat
            {0.75, 0.30, 0.40, 0.10, 0.00},   // F: top teeth on the lower lip
            {0.80, 0.70, 0.85, 0.04, 0.22},   // L: open, tongue up
            {0.90, 0.28, 0.32, 0.30, 0.00},   // S: teeth together
            {0.82, 0.45, 0.55, 0.15, 0.06},   // D: a little open, teeth and tongue
            {0.60, 0.50, 0.80, 0.05, 0.02},   // R: rounded, a little open
            {0.70, 0.55, 0.75, 0.00, 0.03},   // Uh: half open
            {1.00, 0.68, 0.68, 0.18, 0.10},   // Smile: wide, corners up, teeth
            {0.70, 1.00, 1.40, 0.00, 0.04}};  // Surprised: tallest
    private static final double[] WEIGHT = {1.5, 2.0, 1.0, 3.0, 2.0};
    /** The voice's own shapes are a little cheaper to give, so a sheet short of drawings fills these first. */
    private static final double VOICE = 0.9;
    private static final List<String> VOICE_SHAPES = Arrays.asList("Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "S");

    /** One drawing's measures (null fields never: an empty drawing measures zero everywhere). */
    public static final class Measure {
        /** Painted box in its own pixels. */
        public int w, h;
        /** Shares of the painted box. */
        public double teeth, tongue;
    }

    /** Measures one drawing (ARGB, {@code w} by {@code h}; see-through or a removed background is not paint). */
    public static Measure measure(int[] px, int w, int h) {
        Measure m = new Measure();
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if ((px[y * w + x] >>> 24) > 40) {
                    if (x < x0) x0 = x;
                    if (x > x1) x1 = x;
                    if (y < y0) y0 = y;
                    if (y > y1) y1 = y;
                }
        if (x1 < 0) return m;
        m.w = x1 - x0 + 1;
        m.h = y1 - y0 + 1;
        int teeth = 0, tongue = 0;
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++) {
                int c = px[y * w + x];
                if ((c >>> 24) <= 128) continue;
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
                if (lo > 200 && hi - lo < 40) teeth++;                                   // white, not tinted
                else if (r > 150 && r - g > 60 && r - b > 10 && g > 40) tongue++;       // pink or light red, not the dark mouth inside
            }
        double area = (double) m.w * m.h;
        m.teeth = teeth / area;
        m.tongue = tongue / area;
        return m;
    }

    /** How far a drawing is from a shape's usual look (0 = exactly it). {@code widest}: the widest drawing on the sheet. */
    static double cost(Measure m, int widest, int shape) {
        if (m.w <= 0 || widest <= 0) return Double.MAX_VALUE;
        double w = (double) m.w / widest, h = (double) m.h / widest, ar = Math.min(2, (double) m.h / m.w);
        double[] f = {w, h, ar, m.teeth, m.tongue}, want = LOOKS[shape];
        double d = 0;
        for (int i = 0; i < f.length; i++) d += WEIGHT[i] * Math.abs(f[i] - Math.min(2, want[i]));
        return VOICE_SHAPES.contains(SHAPES[shape]) ? d * VOICE : d;
    }

    /**
     * The guess for a whole sheet: for each drawing, its shape name, or null (left over, or empty). Each shape goes to one drawing at
     * most, the closest pairs first. A sheet always gets a resting mouth (Neutral) when it has any drawing at all: the voice falls
     * back to it.
     */
    public static String[] guess(List<Measure> cells) {
        int n = cells.size(), widest = 0;
        for (Measure m : cells) widest = Math.max(widest, m.w);
        String[] out = new String[n];
        boolean[] cellUsed = new boolean[n], shapeUsed = new boolean[SHAPES.length];
        List<double[]> pairs = new ArrayList<>();
        for (int c = 0; c < n; c++) {
            if (cells.get(c).w <= 0) {
                cellUsed[c] = true;
                continue;
            }
            for (int s = 0; s < SHAPES.length; s++) pairs.add(new double[]{cost(cells.get(c), widest, s), c, s});
        }
        pairs.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : a[1] != b[1] ? Double.compare(a[1], b[1]) : Double.compare(a[2], b[2]));
        for (double[] p : pairs) {
            int c = (int) p[1], s = (int) p[2];
            if (cellUsed[c] || shapeUsed[s]) continue;
            cellUsed[c] = true;
            shapeUsed[s] = true;
            out[c] = SHAPES[s];
        }
        if (!shapeUsed[0]) {                                   // no resting mouth: the closest drawing to one becomes it
            int best = -1;
            double bd = Double.MAX_VALUE;
            for (int c = 0; c < n; c++) {
                double d = cost(cells.get(c), widest, 0);
                if (d < bd) {
                    bd = d;
                    best = c;
                }
            }
            if (best >= 0) out[best] = SHAPES[0];
        }
        return out;
    }

    /** One tap on a drawing's sound: it becomes {@code shape}, and the drawing that had that shape gives it up (one drawing per shape). */
    public static void set(String[] guess, int cell, String shape) {
        if (cell < 0 || cell >= guess.length) return;
        if (shape != null) for (int i = 0; i < guess.length; i++) if (i != cell && shape.equals(guess[i])) guess[i] = null;
        guess[cell] = shape;
    }
}
