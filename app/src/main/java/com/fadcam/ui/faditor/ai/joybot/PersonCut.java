package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * People in a photo (P110): which of them is meant, and that one cut out of a busy background.
 *
 * <p>{@link PeopleFinder} gives one rough mask per person (how sure the body model is, 0..1 per point). Here they are put
 * in order from the left, a double find is dropped, the person's words pick one ("the left one", "2", "everyone"), and the
 * rough edge is moved onto the photo's own edges (a guided filter: where the photo has an edge the mask takes it, where the
 * photo is even the mask stays smooth). Pure Java on arrays: tested on the PC, no Android.</p>
 */
public final class PersonCut {
    private PersonCut() { }

    /** {@link #pick}: every person found. */
    public static final int EVERYONE = -1;
    /** {@link #pick}: the words do not say which one. */
    public static final int UNCLEAR = -2;

    /** One person's mask with where they stand, in shares of the photo. */
    public static final class Person {
        @NonNull public final float[] mask;
        public final int w, h;
        public final double left, top, right, bottom, share;

        public Person(@NonNull float[] mask, int w, int h) {
            if (w <= 0 || h <= 0 || mask.length < w * h) throw new IllegalArgumentException("mask size");
            this.mask = mask;
            this.w = w;
            this.h = h;
            int x0 = w, y0 = h, x1 = -1, y1 = -1, n = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (mask[y * w + x] < 0.5f) continue;
                    n++;
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                    y0 = Math.min(y0, y);
                    y1 = Math.max(y1, y);
                }
            }
            left = n == 0 ? 0 : x0 / (double) w;
            top = n == 0 ? 0 : y0 / (double) h;
            right = n == 0 ? 0 : (x1 + 1) / (double) w;
            bottom = n == 0 ? 0 : (y1 + 1) / (double) h;
            share = n / (double) (w * h);
        }

        double middle() { return (left + right) / 2; }
    }

    /**
     * Where to look, as {x, width} over the full height: the whole photo, then overlapping parts of it. The body model often
     * sees only one person of a group in the whole picture, and the others once they fill more of what it looks at.
     */
    @NonNull
    public static List<int[]> parts(int w, int h) {
        List<int[]> out = new ArrayList<>();
        out.add(new int[] {0, w});
        double[] widths = w >= h ? new double[] {0.66, 0.4} : new double[] {0.66};
        for (double share : widths) {
            int pw = Math.max(1, (int) Math.round(w * share)), n = share > 0.5 ? 2 : 4;
            for (int i = 0; i < n; i++) out.add(new int[] {(int) Math.round((w - pw) * i / (n - 1.0)), pw});
        }
        return out;
    }

    /** A mask found in the part {@code x, pw} of a {@code w x h} photo, laid over the whole photo. */
    @NonNull
    public static Person placed(@NonNull float[] mask, int mw, int mh, int x, int pw, int w, int h) {
        if (mask.length < mw * mh) throw new IllegalArgumentException("mask size");
        if (x == 0 && pw == w && mw == w && mh == h) return new Person(mask, w, h);
        float[] out = new float[w * h];
        for (int j = 0; j < h; j++) {
            float my = Math.max(0, Math.min(mh - 1f, (j + 0.5f) * mh / h - 0.5f));
            for (int i = Math.max(0, x); i < Math.min(w, x + pw); i++) {
                out[j * w + i] = at(mask, mw, mh, Math.max(0, Math.min(mw - 1f, (i - x + 0.5f) * mw / pw - 0.5f)), my);
            }
        }
        return new Person(out, w, h);
    }

    /** From the left, without specks (under 0.4% of the photo) and without the same person found twice. */
    @NonNull
    public static List<Person> fromTheLeft(@NonNull List<Person> found) {
        List<Person> big = new ArrayList<>(found);
        big.sort((a, b) -> Double.compare(b.share, a.share));
        List<Person> out = new ArrayList<>();
        for (Person p : big) {
            boolean keep = p.share >= 0.004;
            for (Person o : out) keep &= overlap(p, o) < 0.6;
            if (keep) out.add(p);
        }
        out.sort((a, b) -> Double.compare(a.middle(), b.middle()));
        return out;
    }

    /** How much of the smaller one lies in the other, 0..1. */
    static double overlap(@NonNull Person a, @NonNull Person b) {
        if (a.w != b.w || a.h != b.h) return 0;
        int both = 0, na = 0, nb = 0;
        for (int i = 0; i < a.w * a.h; i++) {
            boolean x = a.mask[i] >= 0.5f, y = b.mask[i] >= 0.5f;
            if (x) na++;
            if (y) nb++;
            if (x && y) both++;
        }
        int less = Math.min(na, nb);
        return less == 0 ? 0 : both / (double) less;
    }

    /** Whom the words mean: an index into {@code people}, {@link #EVERYONE} or {@link #UNCLEAR}. */
    public static int pick(@Nullable String who, @NonNull List<Person> people) {
        int n = people.size();
        if (n == 0) return UNCLEAR;
        String s = who == null ? "" : who.toLowerCase(Locale.ROOT).trim();
        if (s.isEmpty()) return n == 1 ? 0 : UNCLEAR;
        if (s.matches(".*\\b(everyone|everybody|all|both|them)\\b.*")) return EVERYONE;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+").matcher(s);
        int number = m.find() ? Integer.parseInt(m.group().substring(0, Math.min(4, m.group().length()))) : 0;
        String[] words = {"first", "second", "third", "fourth", "fifth", "sixth"};
        for (int i = 0; i < words.length && number == 0; i++) if (s.matches(".*\\b" + words[i] + "\\b.*")) number = i + 1;
        if (number > 0) {
            boolean fromRight = s.contains("from the right");
            return number > n ? UNCLEAR : fromRight ? n - number : number - 1;
        }
        if (s.contains("left")) return 0;
        if (s.contains("right")) return n - 1;
        if (s.contains("middle") || s.contains("centre") || s.contains("center")) return n % 2 == 1 ? n / 2 : UNCLEAR;
        int best = 0;
        if (s.contains("biggest") || s.contains("largest") || s.contains("nearest") || s.contains("closest")) {
            for (int i = 1; i < n; i++) if (people.get(i).share > people.get(best).share) best = i;
            return best;
        }
        if (s.contains("smallest")) {
            for (int i = 1; i < n; i++) if (people.get(i).share < people.get(best).share) best = i;
            return best;
        }
        if (s.contains("tallest")) {
            for (int i = 1; i < n; i++) if (people.get(i).top < people.get(best).top) best = i;
            return best;
        }
        return UNCLEAR;
    }

    /** "1 at the left, 2 in the middle, 3 at the right", with how much of the photo each takes. */
    @NonNull
    public static String describe(@NonNull List<Person> people) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < people.size(); i++) {
            Person p = people.get(i);
            double x = p.middle();
            b.append(i == 0 ? "" : ", ").append(i + 1).append(x < 0.36 ? " at the left" : x > 0.64 ? " at the right" : " in the middle")
                    .append(" (").append(Math.max(1, Math.round(p.share * 100))).append("% of the photo)");
        }
        return b.toString();
    }

    /** The masks of {@code people} joined into one. */
    @NonNull
    public static Person together(@NonNull List<Person> people) {
        Person a = people.get(0);
        float[] m = a.mask.clone();
        for (Person p : people) for (int i = 0; i < m.length; i++) m[i] = Math.max(m[i], p.mask[i]);
        return new Person(m, a.w, a.h);
    }

    /**
     * {@code src} (ARGB, {@code w x h}) with everything but the person see-through, same size. Where someone else's mask is
     * the surer one, that point is theirs.
     */
    @NonNull
    public static int[] cut(@NonNull int[] src, int w, int h, @NonNull Person who, @NonNull List<Person> others) {
        if (w <= 0 || h <= 0 || src.length < w * h) throw new IllegalArgumentException("picture size");
        int mw = who.w, mh = who.h, n = mw * mh;
        float[] mask = who.mask.clone();
        for (Person o : others) {
            if (o == who || o.w != mw || o.h != mh) continue;
            for (int i = 0; i < n; i++) if (o.mask[i] > mask[i]) mask[i] = Math.max(0f, mask[i] - 2 * (o.mask[i] - mask[i]));
        }
        float[][] grey = shrink(src, w, h, mw, mh);
        int r = Math.max(2, Math.round(Math.min(mw, mh) / 40f));
        float[][] ab = guided(grey, mask, mw, mh, r, 4e-4f);
        float[] near = box(mask, mw, mh, r);   // nothing far from the mask comes in, however alike in colour
        float[] alpha = new float[w * h];
        for (int y = 0; y < h; y++) {
            float my = Math.max(0, Math.min(mh - 1f, (y + 0.5f) * mh / h - 0.5f));
            for (int x = 0; x < w; x++) {
                float mx = Math.max(0, Math.min(mw - 1f, (x + 0.5f) * mw / w - 0.5f));
                int c = src[y * w + x];
                float v = at(ab[3], mw, mh, mx, my)
                        + at(ab[0], mw, mh, mx, my) * ((c >> 16) & 255) / 255f
                        + at(ab[1], mw, mh, mx, my) * ((c >> 8) & 255) / 255f
                        + at(ab[2], mw, mh, mx, my) * (c & 255) / 255f;
                float close = Math.min(1f, at(near, mw, mh, mx, my) * 6f);
                v = Math.max(0f, Math.min(1f, (v - 0.2f) / 0.6f)) * close;
                alpha[y * w + x] = v * v * (3 - 2 * v);
            }
        }
        return colours(src, alpha, w, h, Math.max(2, Math.round(Math.min(w, h) / 200f)));
    }

    /** The cut picture; on the soft rim the background's colour gives way to the person's own from just inside. */
    private static int[] colours(int[] src, float[] alpha, int w, int h, int r) {
        int n = w * h;
        float[] solid = new float[n];
        for (int i = 0; i < n; i++) solid[i] = alpha[i] > 0.95f ? 1f : 0f;
        float[] weight = box(solid, w, h, r * 2);
        int[] out = new int[n];
        float[][] own = new float[3][];
        for (int k = 0; k < 3; k++) {
            float[] c = new float[n];
            for (int i = 0; i < n; i++) c[i] = solid[i] * ((src[i] >> (16 - 8 * k)) & 255);
            own[k] = box(c, w, h, r * 2);
        }
        for (int i = 0; i < n; i++) {
            float a = alpha[i];
            int whole = Math.round(a * (src[i] >>> 24));
            if (whole <= 2) continue;
            if (a > 0.95f || weight[i] < 0.02f) {
                out[i] = (whole << 24) | (src[i] & 0xFFFFFF);
                continue;
            }
            int rgb = 0;
            for (int k = 0; k < 3; k++) {
                float mine = (src[i] >> (16 - 8 * k)) & 255, inside = own[k][i] / weight[i];
                rgb = (rgb << 8) | Math.max(0, Math.min(255, Math.round(mine * a + inside * (1 - a))));
            }
            out[i] = (whole << 24) | rgb;
        }
        return out;
    }

    /** The photo at the mask's size: red, green and blue, 0..1. */
    private static float[][] shrink(int[] src, int w, int h, int mw, int mh) {
        float[][] out = new float[3][mw * mh];
        int[] count = new int[mw * mh];
        for (int y = 0; y < h; y++) {
            int my = Math.min(mh - 1, y * mh / h);
            for (int x = 0; x < w; x++) {
                int i = my * mw + Math.min(mw - 1, x * mw / w), c = src[y * w + x];
                out[0][i] += (c >> 16) & 255;
                out[1][i] += (c >> 8) & 255;
                out[2][i] += c & 255;
                count[i]++;
            }
        }
        for (int i = 0; i < count.length; i++) {
            if (count[i] > 0) {
                for (int k = 0; k < 3; k++) out[k][i] /= 255f * count[i];
            } else {   // a mask finer than the photo: the photo's nearest point
                int x = (i % mw) * w / mw, y = (i / mw) * h / mh, c = src[y * w + x];
                for (int k = 0; k < 3; k++) out[k][i] = ((c >> (16 - 8 * k)) & 255) / 255f;
            }
        }
        return out;
    }

    /** The colour guided filter: smoothed coefficients {ar, ag, ab, b} with mask = ar R + ag G + ab B + b. */
    private static float[][] guided(float[][] rgb, float[] p, int w, int h, int r, float eps) {
        int n = w * h;
        float[] mp = box(p, w, h, r);
        float[][] m = new float[3][], cov = new float[3][];
        for (int k = 0; k < 3; k++) {
            m[k] = box(rgb[k], w, h, r);
            cov[k] = box(times(rgb[k], p), w, h, r);
        }
        float[][] v = new float[6][];
        int[][] at = {{0, 0}, {0, 1}, {0, 2}, {1, 1}, {1, 2}, {2, 2}};
        for (int k = 0; k < 6; k++) v[k] = box(times(rgb[at[k][0]], rgb[at[k][1]]), w, h, r);
        float[][] out = new float[4][n];
        for (int i = 0; i < n; i++) {
            double rr = v[0][i] - m[0][i] * m[0][i] + eps, rg = v[1][i] - m[0][i] * m[1][i], rb = v[2][i] - m[0][i] * m[2][i];
            double gg = v[3][i] - m[1][i] * m[1][i] + eps, gb = v[4][i] - m[1][i] * m[2][i], bb = v[5][i] - m[2][i] * m[2][i] + eps;
            double cr = cov[0][i] - m[0][i] * mp[i], cg = cov[1][i] - m[1][i] * mp[i], cb = cov[2][i] - m[2][i] * mp[i];
            double i00 = gg * bb - gb * gb, i01 = gb * rb - rg * bb, i02 = rg * gb - gg * rb;
            double det = rr * i00 + rg * i01 + rb * i02;
            double i11 = rr * bb - rb * rb, i12 = rb * rg - rr * gb, i22 = rr * gg - rg * rg;
            double a = 0, b = 0, c = 0;
            if (Math.abs(det) > 1e-14) {
                a = (i00 * cr + i01 * cg + i02 * cb) / det;
                b = (i01 * cr + i11 * cg + i12 * cb) / det;
                c = (i02 * cr + i12 * cg + i22 * cb) / det;
            }
            out[0][i] = (float) a;
            out[1][i] = (float) b;
            out[2][i] = (float) c;
            out[3][i] = (float) (mp[i] - a * m[0][i] - b * m[1][i] - c * m[2][i]);
        }
        for (int k = 0; k < 4; k++) out[k] = box(out[k], w, h, r);
        return out;
    }

    private static float[] times(float[] a, float[] b) {
        float[] out = new float[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[i] * b[i];
        return out;
    }

    /** The mean of the {@code 2r+1} square around each point (cut at the borders). */
    static float[] box(float[] a, int w, int h, int r) {
        float[] mid = new float[w * h], out = new float[w * h];
        double[] sum = new double[Math.max(w, h) + 1];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) sum[x + 1] = sum[x] + a[y * w + x];
            for (int x = 0; x < w; x++) {
                int from = Math.max(0, x - r), to = Math.min(w, x + r + 1);
                mid[y * w + x] = (float) ((sum[to] - sum[from]) / (to - from));
            }
        }
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) sum[y + 1] = sum[y] + mid[y * w + x];
            for (int y = 0; y < h; y++) {
                int from = Math.max(0, y - r), to = Math.min(h, y + r + 1);
                out[y * w + x] = (float) ((sum[to] - sum[from]) / (to - from));
            }
        }
        return out;
    }

    private static float at(float[] a, int w, int h, float x, float y) {
        int x0 = (int) x, y0 = (int) y, x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
        float fx = x - x0, fy = y - y0;
        return (a[y0 * w + x0] * (1 - fx) + a[y0 * w + x1] * fx) * (1 - fy) + (a[y1 * w + x0] * (1 - fx) + a[y1 * w + x1] * fx) * fy;
    }
}
