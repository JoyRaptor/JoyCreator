package com.fadcam.ui.library;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a palette, paper or brush file looks like on its Library tile. Pure Java so the reading is tested on a
 * plain JVM. The reading is deliberately tolerant: colours are any quoted "#RGB", "#RRGGBB" or "#AARRGGBB"
 * text anywhere in the file, so a hand-edited or pack file of a slightly different shape still shows its colours.
 */
public final class SupplySwatch {

    private SupplySwatch() {}

    /** Warm off-white, used when a paper names no colour. */
    public static final int DEFAULT_PAPER = 0xFFF4EFE6;
    /** A brush never draws thinner than this fraction of the tile's stroke room. */
    public static final float MIN_WIDTH = 0.12f;

    private static final Pattern HEX = Pattern.compile("\"#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})\"");
    private static final Pattern SIZE = Pattern.compile(
            "\"(?:size|width|radius)\"\\s*:\\s*(-?[0-9]*\\.?[0-9]+)");

    /** The distinct colours in file order, at most {@code max}, as opaque-or-not ARGB ints. */
    public static int[] colours(String json, int max) {
        if (json == null || max <= 0) return new int[0];
        List<Integer> out = new ArrayList<>();
        Matcher m = HEX.matcher(json);
        while (m.find() && out.size() < max) {
            Integer c = parse(m.group(1));
            if (!out.contains(c)) out.add(c);
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    private static int parse(String h) {
        if (h.length() == 3) {
            int r = Integer.parseInt(h.substring(0, 1), 16), g = Integer.parseInt(h.substring(1, 2), 16),
                    b = Integer.parseInt(h.substring(2, 3), 16);
            return 0xFF000000 | (r * 17) << 16 | (g * 17) << 8 | b * 17;
        }
        long v = Long.parseLong(h, 16);
        return h.length() == 6 ? (int) (0xFF000000L | v) : (int) v;
    }

    /** A paper's colour: the first colour it names, else {@link #DEFAULT_PAPER}. */
    public static int paperColour(String json) {
        int[] c = colours(json, 1);
        return c.length == 0 ? DEFAULT_PAPER : c[0] | 0xFF000000;   // paper is always solid
    }

    /** A brush's stroke thickness as 0..1 of the room on the tile: its size if the file has one, else half. */
    public static float brushWidth(String json) {
        if (json == null) return 0.5f;
        Matcher m = SIZE.matcher(json);
        if (!m.find()) return 0.5f;
        float v;
        try {
            v = Float.parseFloat(m.group(1));
        } catch (NumberFormatException e) {
            return 0.5f;
        }
        return Math.max(MIN_WIDTH, Math.min(1f, v));
    }

    /** A gentle S-curve sample stroke: {@code n} heights in 0..1 (0 = top of the tile), left to right. */
    public static float[] stroke(int n) {
        float[] y = new float[Math.max(2, n)];
        for (int i = 0; i < y.length; i++) {
            double t = i / (double) (y.length - 1);
            y[i] = (float) (0.5 + 0.28 * Math.sin(t * 2 * Math.PI) * (1 - 0.3 * t));
        }
        return y;
    }
}
