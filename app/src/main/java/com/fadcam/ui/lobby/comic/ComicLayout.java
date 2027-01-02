package com.fadcam.ui.lobby.comic;

/**
 * Where the panels of the lobby's page stand: rows of slanted panels, each with a corner cut off it for "something new".
 * Everything in the page's own unit (see {@link #unit}), from its top left. Plain Java, so it is tested off the phone.
 */
public final class ComicLayout {

    public static final float SIDE = 9f, GAP = 8f;
    /** What a panel needs beside its name: the edge, the air round it, its half of the gap. */
    private static final float WORDS_ROUND = 36;
    /** The slit beside the cut corner, measured along the panel's sides: as wide as the gaps when looked at straight. */
    private static final float SLIT = 11f;
    /** How long the cut corner's two sides are; a small panel gets a smaller one. */
    private static final float CORNER = 54f, CORNER_BIG = 66f;
    /** A cell under the finger takes this much more of its row, and its row of the page. */
    private static final float FLEX_WIDE = .3f, FLEX_TALL = .55f;

    /** One panel. Points are x, y, x, y... clockwise from the top left. */
    public static final class Panel {
        /** The picture (five points) and the whole panel as if nothing was cut off it (four). */
        public float[] poly, whole;
        /** The corner for something new (three points) and the middle of its mark. */
        public float[] corner;
        public float markX, markY;
        /** The name's left end, its baseline and its size. */
        public float nameX, nameY, nameSize, nameWide;
        /** How far the name stands lower for a small word over it. What is in the picture may stand beside those three. */
        public float lower;
        /** How wide a line of words may be. */
        public float words;
        public int row;

        public float[] box() { return ComicLayout.box(poly); }
    }

    private ComicLayout() {}

    /** Panels in each row, the big one first. */
    static int[] rows(int n, boolean wide) {
        if (wide) switch (n) {
            case 9: return new int[]{2, 3, 4};
            case 8: return new int[]{2, 3, 3};
            case 7: return new int[]{2, 2, 3};
            case 6: return new int[]{2, 4};
            case 5: return new int[]{2, 3};
            case 4: return new int[]{2, 2};
            default: return new int[]{Math.max(1, n)};
        }
        switch (n) {
            case 9: return new int[]{1, 2, 3, 3};
            case 8: return new int[]{1, 2, 2, 3};
            case 7: return new int[]{1, 2, 2, 2};
            case 6: return new int[]{1, 2, 3};
            case 5: return new int[]{1, 2, 2};
            case 4: return new int[]{1, 1, 2};
            case 3: return new int[]{1, 2};
            default: return new int[]{Math.max(1, n)};
        }
    }

    /**
     * How many dp one unit of the page is. The page is drawn for a phone 402 wide; on a screen with more on it everything
     * grows along, gaps and rounding too, or the page would look finer and tighter there than it was made to look.
     */
    public static float unit(float w, float h) {
        float u = wide(w, h) ? Math.min(w / 700, h / 400) : w / 402;
        return Math.max(.9f, Math.min(1.5f, u));
    }

    /** A page wider than it is tall, or nearly, stands its panels side by side. */
    public static boolean wide(float w, float h) { return w > h * .84f; }

    /**
     * @param names how wide each room's name is at a size of 1
     * @param lit   0..1 for each panel: how much the finger has it
     * @param left  the cut corner is for a left thumb
     */
    public static Panel[] place(float w, float h, float[] names, float[] lit, boolean left) {
        return place(w, h, names, lit, left, null, null);
    }

    /** @param own   panels in each row, where a page has its own idea of that; null: {@link #rows}
     *  @param share how tall each of those rows is against the others; null: the first one is the tallest */
    static Panel[] place(float w, float h, float[] names, float[] lit, boolean left, int[] own, float[] share) {
        int n = names.length;
        boolean wide = wide(w, h);
        int[] count = own != null ? own : rows(n, wide);
        int rows = count.length;
        float[] tall = new float[rows], y = new float[rows + 1];
        float all = 0;
        for (int i = 0, k = 0; i < rows; i++) {
            float most = 0;
            for (int j = 0; j < count[i]; j++) most = Math.max(most, lit[k++]);
            tall[i] = (share != null ? share[i] : i == 0 ? (wide ? 1.4f : 1.75f) : i == 1 && rows > 2 && !wide ? 1.18f : 1f) + most * FLEX_TALL;
            all += tall[i];
        }
        for (int i = 0; i < rows; i++) y[i + 1] = y[i] + h * tall[i] / all;
        Panel[] out = new Panel[n];
        for (int i = 0, k = 0; i < rows; k += count[i], i++) {
            int q = count[i];
            float mean = 0, sum = 0;
            for (int j = 0; j < q; j++) mean += names[k + j] / q;
            float even = Math.max(1, (w - 2 * SIDE - q * WORDS_ROUND) / (mean * q));       // the size at which every name of the row just fits
            float[] part = new float[q], calm = new float[q], x = new float[q + 1];
            float rest = 0;
            for (int j = 0; j < q; j++) {
                float big = wide && i == 0 && j == 0 ? 1.7f : 1f;
                rest += calm[j] = big * Math.max(.72f, (names[k + j] * even + WORDS_ROUND) / (mean * even + WORDS_ROUND));
                sum += part[j] = calm[j] * (1 + lit[k + j] * FLEX_WIDE);
            }
            x[0] = SIDE;
            for (int j = 0; j < q; j++) x[j + 1] = x[j] + (w - 2 * SIDE) * part[j] / sum;
            float lean = (i % 2 == 0 ? 1 : -1) * Math.min(15, (y[i + 1] - y[i]) * .09f);
            for (int j = 0; j < q; j++) {
                float above = i > 0 ? GAP / 2 : 0, under = i < rows - 1 ? GAP / 2 : 0;
                float l = j > 0 ? GAP / 2 : 0, r = j < q - 1 ? GAP / 2 : 0;
                float ax = edge(x, j, q, lean) + l, bx = edge(x, j + 1, q, lean) - r;
                float cx = edge(x, j + 1, q, -lean) - r, dx = edge(x, j, q, -lean) + l;
                float ay = slope(y, i, rows, ax, w) + above, by = slope(y, i, rows, bx, w) + above;
                float cy = slope(y, i + 1, rows, cx, w) - under, dy = slope(y, i + 1, rows, dx, w) - under;
                out[k + j] = panel(new float[]{ax, ay, bx, by, cx, cy, dx, dy}, k + j == 0, left, i);
            }
            // one size for the names of a row
            float size = Math.min(q == 1 ? i == 0 ? 46 : 26 : wide && i == 0 ? 38 : 30, Math.max(q == 1 ? 22 : 15, (y[i + 1] - y[i]) * .23f));   // a low row keeps room for its pictures
            for (int j = 0; j < q; j++) size = Math.min(size, ((w - 2 * SIDE) * calm[j] / rest - WORDS_ROUND) / names[k + j]);
            for (int j = 0; j < q; j++) {
                Panel p = out[k + j];
                float s = Math.min(size, p.words / names[k + j]);      // less only while another one swells
                p.nameSize = s;
                p.nameWide = s * names[k + j];
                p.nameY = Math.max(p.whole[1], p.whole[3]) + 10 + s * .74f;
            }
        }
        return out;
    }

    private static float edge(float[] x, int u, int q, float lean) { return u == 0 ? x[0] : u == q ? x[q] : x[u] + lean; }

    /** The line between two rows leans one way, the next one the other. */
    private static float slope(float[] y, int i, int rows, float x, float w) {
        return i == 0 || i == rows ? y[i] : y[i] + (i % 2 == 1 ? 10 : -10) * (1 - 2 * x / w);
    }

    private static Panel panel(float[] w, boolean big, boolean left, int row) {
        Panel p = new Panel();
        p.row = row;
        p.whole = w;
        int c = left ? 6 : 4, up = left ? 0 : 2, side = left ? 4 : 6;
        float s = Math.min(big ? CORNER_BIG : CORNER, Math.min(w[7] - w[1], w[2] - w[0]) * (left ? .46f : .56f));   // on the left it lies under the name
        float[] a = to(w, c, up, s), b = to(w, c, side, s), a2 = to(w, c, up, s + SLIT), b2 = to(w, c, side, s + SLIT);
        p.corner = left ? new float[]{a[0], a[1], b[0], b[1], w[c], w[c + 1]} : new float[]{a[0], a[1], w[c], w[c + 1], b[0], b[1]};
        p.poly = left ? new float[]{w[0], w[1], w[2], w[3], w[4], w[5], b2[0], b2[1], a2[0], a2[1]}
                : new float[]{w[0], w[1], w[2], w[3], a2[0], a2[1], b2[0], b2[1], w[6], w[7]};
        p.markX = (a[0] + b[0] + w[c]) / 3 + (left ? -2 : 2);
        p.markY = (a[1] + b[1] + w[c + 1]) / 3 + 2;
        float low = left ? a2[0] : w[6];
        p.nameX = Math.max(w[0], low > w[0] + 8 ? w[0] + 3 : w[0]) + 12;
        p.words = Math.min(w[2] - w[0], box(p.poly)[2]) - 25;
        return p;
    }

    private static float[] to(float[] w, int from, int at, float d) {
        float x = w[at] - w[from], y = w[at + 1] - w[from + 1], l = Math.max(.01f, (float) Math.hypot(x, y));
        return new float[]{w[from] + x * d / l, w[from + 1] + y * d / l};
    }

    /**
     * A photo in a panel: as large as lets what matters in it ({@code main}: left, top, right, bottom, 0..1) stand clear of the
     * words and the corner, and never so small that its own edge shows. {@code wordsEnd}: where the words end; {@code over}: how far
     * it must reach past the window {@code b}. {@code main} may go on with four more: the part to go closer to where the whole
     * would leave half the window empty (a square one). Returns its scale, x and y.
     */
    static float[] scene(Panel p, float[] b, float over, float wordsEnd, boolean left, float w, float h, float[] main) {
        return scene(p, b, over, wordsEnd, 0, left, w, h, main);
    }

    /** {@code deep}: how much lower than one line the words under the name reach. */
    static float[] scene(Panel p, float[] b, float over, float wordsEnd, float deep, boolean left, float w, float h, float[] main) {
        float[] t = place(p, b, over, wordsEnd, deep, left, w, h, main, 0);
        float fills = (main[2] - main[0]) * w * t[0] * (main[3] - main[1]) * h * t[0] / (b[2] * b[3]);
        return main.length > 4 && fills < .55f ? place(p, b, over, wordsEnd, deep, left, w, h, main, 4) : t;
    }

    private static float[] place(Panel p, float[] b, float over, float wordsEnd, float deep, boolean left, float w, float h, float[] all, int at) {
        float[] main = {all[at], all[at + 1], all[at + 2], all[at + 3]};
        float[] o = box(p.poly), q = box(p.corner);
        float wide = (main[2] - main[0]) * w, tall = (main[3] - main[1]) * h;
        float l = o[0] + (left ? q[2] * .5f : 8), r = o[0] + o[2] - (left ? 8 : q[2] * .5f), top = p.nameY - p.lower + 25 + deep, foot = o[1] + o[3] - 7;
        float s = Math.min((r - l) / wide, (foot - top) / tall);
        float l2 = wordsEnd + 10, r2 = o[0] + o[2] - q[2] * .8f, top2 = Math.max(p.whole[1], p.whole[3]) + 6, foot2 = Math.min(p.whole[5], p.whole[7]) - 6;
        float beside = Math.min((r2 - l2) / wide, (foot2 - top2) / tall);
        float least = Math.max((b[2] + 2 * over) / w, (b[3] + 2 * over) / h);
        boolean under = least * tall < (foot - top) * 1.12f;       // as small as it may be, it has its place under the words
        if (!left && (beside > s * 1.2f || !under && r2 - l2 > wide * least * .6f)) { s = beside; l = l2; r = r2; top = top2; foot = foot2; }
        s = Math.max(s, least);
        float x = (l + r) / 2 - (main[0] + main[2]) / 2 * w * s, y = (top + foot) / 2 - (main[1] + main[3]) / 2 * h * s;
        return new float[]{s, Math.max(b[0] + b[2] + over - w * s, Math.min(b[0] - over, x)), Math.max(b[1] + b[3] + over - h * s, Math.min(b[1] - over, y))};
    }

    /** x, y, width and height of what holds these points. */
    public static float[] box(float[] p) {
        float a = p[0], b = p[1], c = a, d = b;
        for (int i = 2; i < p.length; i += 2) {
            a = Math.min(a, p[i]); c = Math.max(c, p[i]);
            b = Math.min(b, p[i + 1]); d = Math.max(d, p[i + 1]);
        }
        return new float[]{a, b, c - a, d - b};
    }

    public static boolean inside(float[] p, float x, float y) {
        boolean in = false;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2)
            if (p[i + 1] > y != p[j + 1] > y && x < (p[j] - p[i]) * (y - p[i + 1]) / (p[j + 1] - p[i + 1]) + p[i]) in = !in;
        return in;
    }

    /**
     * What is under a finger: the panel's number, plus 100 for its corner; -1 for nothing. The gaps belong to the nearest
     * panel, and a corner takes a little more than is drawn of it, so that a thumb need not aim.
     */
    public static int hit(Panel[] all, float x, float y) {
        for (int i = 0; i < all.length; i++) {
            Panel p = all[i];
            if (inside(grown(p.corner, 9), x, y) && inside(grown(p.whole, 4), x, y)) return 100 + i;
        }
        for (int i = 0; i < all.length; i++) if (inside(all[i].whole, x, y)) return i;
        int near = -1;
        float least = 14f;
        for (int i = 0; i < all.length; i++) {
            float d = away(all[i].whole, x, y);
            if (d < least) { least = d; near = i; }
        }
        return near;
    }

    /** How far a point is from the nearest side. */
    private static float away(float[] p, float x, float y) {
        float least = 1e9f;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
            float dx = p[i] - p[j], dy = p[i + 1] - p[j + 1], l = Math.max(.01f, dx * dx + dy * dy);
            float t = Math.max(0, Math.min(1, ((x - p[j]) * dx + (y - p[j + 1]) * dy) / l));
            least = Math.min(least, (float) Math.hypot(x - p[j] - t * dx, y - p[j + 1] - t * dy));
        }
        return least;
    }

    private static float[] grown(float[] p, float by) {
        float mx = 0, my = 0;
        int n = p.length / 2;
        for (int i = 0; i < p.length; i += 2) { mx += p[i] / n; my += p[i + 1] / n; }
        float[] o = new float[p.length];
        for (int i = 0; i < p.length; i += 2) {
            float x = p[i] - mx, y = p[i + 1] - my, l = Math.max(.01f, (float) Math.hypot(x, y));
            o[i] = p[i] + x / l * by * 1.4f;
            o[i + 1] = p[i + 1] + y / l * by * 1.4f;
        }
        return o;
    }
}
