package com.fadcam.ui.library;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * FLD-d3: the hand a sticky note is written in. Our own letters, each a few single pen strokes kept as short path
 * strings (no font file, so no licence): A to Z, a to z, 0 to 9 and the common marks. A note is never mixed: when one
 * of its letters is not here (an accent, Arabic, Chinese), the whole note is set in the phone's own letters instead.
 * Baseline 0, x-height 10, capitals 15.5, drawn for a letter size of 20.
 */
final class StoryBoardHand {

    private static final float[] ADV = new float[128];
    private static final Path[] GLYPH = new Path[128];

    private StoryBoardHand() {}

    static {
        put('a', 10.4f, "M8,-9C6,-11 1,-10 1,-5C1,0 6,1 8,-4M8.5,-10C8,-5 8,-1 10,0");
        put('b', 10.2f, "M1.5,-17C1.5,-10 1.5,-5 1.5,0M1.5,-5C3,-11 9,-11 9,-5.5C9,0 4,1.5 1.5,-1.5");
        put('c', 9.2f, "M8,-8.5C6,-11 1,-10 1,-5C1,0 6,1 8.5,-2");
        put('d', 10.6f, "M8,-8C6,-11 1,-10 1,-5C1,1 7,1 8.3,-5M9,-17C8.6,-10 8.4,-4 9.6,0");
        put('e', 9.6f, "M1.3,-5C4,-4.8 8,-5.5 8,-7.5C8,-10.5 1,-11 1,-4.5C1,1 6.5,.8 8.8,-2");
        put('f', 7.4f, "M8,-16C5,-18.5 3.3,-16 3.3,-12L3.3,0M.5,-9.5L7,-10");
        put('g', 10f, "M8,-9C6,-11 1,-10 1,-5C1,0 7,0 8,-6M8.5,-10C8.6,-3 9,6 4.5,6.3C2.5,6.4 1,5.5 1,4.5");
        put('h', 10.2f, "M1.5,-17L1.5,0M1.5,-5.5C3,-10.5 8,-11.5 8.2,-6.5C8.3,-4 8,-2 8.8,0");
        put('i', 4.6f, "M2,-10C1.8,-6 1.9,-2 2.6,0M2.2,-14.6L2.4,-14.2");
        put('j', 6f, "M4,-10C4,-4 4.5,6 1.5,6.2C0,6.2 -.6,5 -.5,4.5M4.1,-14.6L4.3,-14.2");
        put('k', 9f, "M1.5,-17L1.5,0M8,-10C6,-7 4,-6 1.8,-5C4,-4.5 6,-2 8.5,0");
        put('l', 4.8f, "M2,-17C1.8,-10 1.5,-3 3,0");
        put('m', 14.8f, "M1.5,-10L1.5,0M1.5,-6C3,-10.5 7,-11 7,-6L7,0M7,-6C8.5,-10.5 12.5,-11 12.5,-6C12.5,-3 12.4,-1 13.2,0");
        put('n', 10.2f, "M1.5,-10L1.5,0M1.5,-5.5C3,-10.5 8,-11 8,-6C8,-3.5 8,-1.5 8.8,0");
        put('o', 10.2f, "M5,-10C0,-10 0,.3 5,.3C10,.3 10,-10 4.2,-9.9");
        put('p', 10.2f, "M1.5,-10L1.6,6.5M1.5,-6C3,-11 9,-11 9,-5.5C9,.5 4,1 1.6,-1.5");
        put('q', 10.2f, "M8,-9C6,-11 1,-10 1,-5C1,0 7,0 8,-6M8.5,-10L8.5,6.5");
        put('r', 7.6f, "M1.5,-10L1.5,0M1.5,-5C2.5,-8.5 4.5,-10.5 7.3,-9.5");
        put('s', 8.7f, "M7.3,-8.7C5,-11 1.3,-10 1.5,-7.6C1.8,-5 7.5,-5.5 7.5,-2.5C7.5,.6 2.5,.9 .8,-1.5");
        put('t', 8f, "M3.6,-14.5C3.3,-9 3,.5 5.5,.2C6.5,.1 7,-.5 7.5,-1M.5,-9.8L7,-10.3");
        put('u', 10.6f, "M1.5,-10C1.2,-4 1.2,.2 4.4,.2C7,.2 8.2,-3 8.3,-10C8.2,-5 8.2,-1.5 9.4,0");
        put('v', 9f, "M1,-10L4.6,0L8.6,-10.3");
        put('w', 13.6f, "M1,-10L3.8,0L6.8,-8.5L9.8,0L13,-10.3");
        put('x', 9f, "M1.3,-10L8,0M8,-10L1,.2");
        put('y', 9.6f, "M1.2,-10L5,-1M9,-10C7,-4 5,3 1.5,6.3");
        put('z', 9.4f, "M1.3,-9.7L8,-10L1.2,0L8.5,-.3");
        put('A', 12f, "M.8,0L6,-15.5L11.3,0M2.7,-5.3L9.5,-5.7");
        put('B', 11.5f, "M1.7,-15L1.7,0M1.2,-15C10,-17 10,-9 2,-8.3C12,-8.8 12,1 1.3,0");
        put('C', 11.7f, "M10.5,-13C7,-17.5 1,-14.5 1,-7.5C1,.5 7.5,1.5 11,-2.5");
        put('D', 12.7f, "M1.8,-15L1.8,0M1,-15C14.5,-16.5 14.5,.5 1.2,0");
        put('E', 10.4f, "M9,-15.2L1.7,-15L1.7,0L9.5,-.3M1.7,-8L7.8,-8.3");
        put('F', 9.6f, "M9,-15.2L1.7,-15L1.7,0M1.7,-8L7.5,-8.3");
        put('G', 12f, "M10.5,-13C7,-17.5 1,-14.5 1,-7.5C1,1 10,1.5 10.7,-6.5L6.7,-6.3");
        put('H', 12f, "M1.7,-15.5L1.7,0M10,-15.5L10,0M1.7,-7.7L10,-8.2");
        put('I', 4.5f, "M2,-15.5L2.2,0");
        put('J', 9f, "M7,-15.5C7.2,-6 7.5,.4 4,.4C2,.4 1,-1 .7,-2.8");
        put('K', 10.8f, "M1.7,-15.5L1.7,0M9.5,-15L1.9,-7L10,0");
        put('L', 9.6f, "M1.7,-15.5L1.7,0L9,-.3");
        put('M', 14.7f, "M1.5,0L2.3,-15.3L7,-5L12,-15.5L13,0");
        put('N', 12f, "M1.7,0L1.7,-15.3L10,-.3L10.2,-15.6");
        put('O', 13f, "M6.6,-15.5C-.8,-15.5 -.8,.4 6.4,.4C13.5,.4 13.5,-15.4 6,-15.4");
        put('P', 10.4f, "M1.7,-15L1.7,0M1.2,-15C11.5,-17 11.5,-7 2,-7");
        put('Q', 13.3f, "M6.6,-15.5C-.8,-15.5 -.8,.4 6.4,.4C13.5,.4 13.5,-15.4 6,-15.4M8,-4L12.5,1.5");
        put('R', 11f, "M1.7,-15L1.7,0M1.2,-15C11.5,-17 11.5,-7 2,-7M5,-7L10,0");
        put('S', 10.6f, "M9,-13.3C6.5,-17 1.2,-15.2 1.4,-11.8C1.7,-7.7 9.5,-8.5 9.5,-4C9.5,1.2 3,1.2 .8,-2.3");
        put('T', 11.3f, "M.5,-15L11,-15.5M5.8,-15.2L5.8,0");
        put('U', 12f, "M1.6,-15.5C1,-4 2,.4 5.8,.4C10,.4 10.5,-5 10.3,-15.5");
        put('V', 11.5f, "M.8,-15.5L5.8,0L11,-15.7");
        put('W', 16.8f, "M.8,-15.5L4.4,0L8.2,-12L12,0L16,-15.7");
        put('X', 11f, "M1.2,-15.3L10,0M10,-15.5L1,.2");
        put('Y', 10.8f, "M1,-15.3L5.7,-7.5M10.3,-15.5L4.4,.2");
        put('Z', 11f, "M1.3,-15L9.6,-15.3L1.2,0L10,-.3");
        put('0', 10.4f, "M5,-15C-.3,-15 -.3,.3 5,.3C10.3,.3 10.3,-15 4.4,-14.9");
        put('1', 7f, "M1.5,-12L4.6,-15L4.7,0");
        put('2', 10f, "M1.3,-12C2.5,-17 9,-15.5 8,-10.5C7.3,-7 3,-3.5 1,0L9.2,-.3");
        put('3', 10f, "M1.3,-14C4,-16.5 8.7,-15 8.2,-11.6C7.8,-9 5.5,-8.3 3.8,-8.2C10,-8.6 10.5,.3 4.6,.4C2.7,.4 1.5,-.6 .8,-1.8");
        put('4', 10.4f, "M7,0L6.8,-15.3L.8,-5L9.5,-5.3");
        put('5', 10f, "M8.5,-15.2L2.6,-15L2,-8.6C6,-10.8 9.3,-8.5 9,-4.5C8.6,.8 3,1.3 .8,-1.6");
        put('6', 10f, "M7.5,-15C2,-12 .8,-6 1.2,-3.5C2,1.8 9,1 8.8,-4C8.6,-8.8 2.5,-8.8 1.3,-3.8");
        put('7', 9.6f, "M1,-15L9,-15.3L4,0");
        put('8', 10f, "M8.3,-12.5C7,-16.7 1.5,-16 1.8,-12.2C2.2,-8.3 8.9,-8.5 8.9,-4C8.9,1.2 1,1.2 1.2,-3.7C1.4,-8 8,-8.4 8.3,-12.5");
        put('9', 9.8f, "M8.2,-11.5C7.5,-16.3 1.3,-16 1.3,-11.2C1.3,-7 7,-6.8 8.3,-11.3C8.5,-6 7.5,-2 5.5,.2");
        put('.', 4.2f, "M1.7,-.5L1.9,-.2");
        put(',', 4.4f, "M2,-.8C2.2,1 1.8,2 .8,3");
        put('\'', 3.6f, "M1.8,-16L1.5,-12.5");
        put('!', 4.6f, "M2.2,-15.5L2,-4.5M2,-.5L2.1,-.2");
        put('?', 9f, "M1.2,-13C3,-17 8.5,-15.5 7.6,-11.5C7,-9 4.2,-8.2 4.2,-4.8M4.2,-.5L4.3,-.2");
        put(':', 4.4f, "M2,-8L2.1,-7.7M2,-1L2.1,-.7");
        put('-', 7f, "M1,-6L6,-6.3");
        put('#', 11.5f, "M4.4,-14L2.6,0M8.8,-14.3L7,-.3M1,-9.5L10.8,-10M.6,-4.4L10.2,-4.9");
        put('(', 5.4f, "M4.5,-17C1,-12 1,-2 4.4,2.5");
        put(')', 5.4f, "M.8,-17C4.4,-12 4.4,-2 .8,2.5");
        put(' ', 6.2f, "");
    }

    private static void put(char ch, float advance, @NonNull String d) {
        ADV[ch] = advance;
        GLYPH[ch] = parse(d);
    }

    /** Only M, L and C with absolute numbers, as the letters above are written. */
    @NonNull
    private static Path parse(@NonNull String d) {
        Path p = new Path();
        int i = 0, n = d.length();
        float[] v = new float[6];
        while (i < n) {
            char cmd = d.charAt(i++);
            int want = cmd == 'C' ? 6 : 2;
            for (int k = 0; k < want; k++) {
                while (i < n && (d.charAt(i) == ',' || d.charAt(i) == ' ')) i++;
                int from = i;
                if (i < n && d.charAt(i) == '-') i++;
                while (i < n && (Character.isDigit(d.charAt(i)) || d.charAt(i) == '.')) i++;
                v[k] = Float.parseFloat(d.substring(from, i));
            }
            if (cmd == 'M') p.moveTo(v[0], v[1]);
            else if (cmd == 'L') p.lineTo(v[0], v[1]);
            else p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]);
        }
        return p;
    }

    /** The same words with the few marks a keyboard changes by itself put back to ones the hand has. */
    @NonNull
    static String plain(@NonNull String s) {
        return s.replace("\u2026", "...").replace('\u2019', '\'').replace('\u2018', '\'').replace('\u00A0', ' ')
                .replace('\u2013', '-').replace('\u2014', '-').replace('\u00B7', '-');
    }

    /** True when every letter of the words (after {@link #plain}) is one of ours. */
    static boolean has(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') continue;
            if (c >= 128 || (GLYPH[c] == null)) return false;
        }
        return true;
    }

    private static float width(@NonNull String t, float k) {
        float n = 0;
        for (int i = 0; i < t.length(); i++) n += ADV[t.charAt(i)] * k;
        return n;
    }

    static float lineHeight(float px) {
        return px * 1.22f;
    }

    /** The words broken into lines no wider than {@code w}; a word longer than a line is cut with a hyphen. */
    @NonNull
    static List<String> lines(@NonNull String s, float w, float px, int max) {
        float k = px / 20f;
        List<String> lines = new ArrayList<>();
        for (String para : s.split("\n")) {
            lines.add("");
            for (String word : para.split(" ")) {
                String t = word;
                while (width(t, k) > w && t.length() > 2) {
                    int n = t.length();
                    while (n > 1 && width(t.substring(0, n) + "-", k) > w) n--;
                    if (!lines.get(lines.size() - 1).isEmpty()) lines.add("");
                    lines.set(lines.size() - 1, t.substring(0, n) + "-");
                    lines.add("");
                    t = t.substring(n);
                }
                String l = lines.get(lines.size() - 1), j = l.isEmpty() ? t : l + " " + t;
                if (!l.isEmpty() && width(j, k) > w) lines.add(t);
                else lines.set(lines.size() - 1, j);
            }
        }
        max = Math.max(1, max);
        if (lines.size() > max) {
            StringBuilder rest = new StringBuilder();
            for (int i = max - 1; i < lines.size(); i++) rest.append(i == max - 1 ? "" : " ").append(lines.get(i));
            String r = rest.toString();
            while (r.length() > 1 && width(r + "...", k) > w) r = r.substring(0, r.length() - 1);
            lines = new ArrayList<>(lines.subList(0, max));
            lines.set(max - 1, r.trim() + "...");
        }
        return lines;
    }

    private static final android.util.LruCache<String, Bitmap> WORDS = new android.util.LruCache<String, Bitmap>(6 << 20) {
        @Override protected int sizeOf(@NonNull String key, @NonNull Bitmap b) { return b.getAllocationByteCount(); }
    };

    /**
     * The words written once into a picture of their own (only how dark each dot is; the ink is chosen when it is
     * drawn), {@code w} wide and {@code h} high, whole lines only. Kept, so a card scrolled back costs nothing.
     */
    @NonNull
    static Bitmap words(@NonNull String s, int w, int h, float px, int seed) {
        String key = w + "x" + h + "@" + Math.round(px * 10) + "#" + seed + ":" + s;
        Bitmap b = WORDS.get(key);
        if (b != null) return b;
        b = write(s, Math.max(1, w), Math.max(1, h), px, seed);
        WORDS.put(key, b);
        return b;
    }

    @NonNull
    private static Bitmap write(@NonNull String s, int w, int h, float px, int seed) {
        float k = px / 20f, lh = lineHeight(px);
        int pad = Math.round(px * .2f);
        List<String> lines = lines(s, w - 2 * pad, px, (int) (h / lh));
        Bitmap ink = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(ink);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(0xFF000000);
        StoryBoardMaterials.Rnd r = new StoryBoardMaterials.Rnd(seed);
        for (int n = 0; n < lines.size(); n++) {
            String t = lines.get(n);
            float by = lh * n + px * .86f, cx = pad + r.next() * 2.5f * k, slope = (r.next() - .6f) * .018f;
            for (int i = 0; i < t.length(); i++) {
                char ch = t.charAt(i);
                Path glyph = GLYPH[ch];
                float jitter = (r.next() - .5f) * 1.1f * k, turn = (r.next() - .5f) * .07f, q = k * (.96f + r.next() * .09f);
                float thick = 1.75f + r.next() * .25f, step = .985f + r.next() * .04f;
                if (glyph != null && !glyph.isEmpty()) {
                    g.save();
                    g.translate(cx, by + (cx - pad) * slope + jitter);
                    g.rotate((float) Math.toDegrees(turn));
                    g.skew(-.09f, 0);
                    g.scale(q, q);
                    p.setAlpha(230);
                    p.setStrokeWidth(thick);
                    g.drawPath(glyph, p);
                    p.setAlpha(102);
                    p.setStrokeWidth(1f);
                    g.translate(.28f, .2f);
                    g.drawPath(glyph, p);
                    g.restore();
                }
                cx += ADV[ch] * k * step;
            }
        }
        Bitmap alpha = ink.extractAlpha();
        ink.recycle();
        return alpha;
    }

    /** How high the words stand when written {@code w} wide. */
    static float heightOf(@NonNull String s, float w, float px) {
        return lines(s, w - 2 * Math.round(px * .2f), px, 99).size() * lineHeight(px);
    }
}
