package com.fadcam.ui.player.edit;

import java.util.Locale;

/**
 * Black and white and the five colour grades of the player toolkit (PTK-7: Warm, Cool, Film, Punchy, Faded), each
 * scaled by how strong it is ({@code amount} 0..1, the chat's slider). Pure.
 *
 * <p>A look is six numbers ({@link #yuv}): how far brightness and the two colour channels are stretched and moved.
 * The saved video applies them to the video's own channels ({@code lutyuv}, no trip through red-green-blue: up to 25
 * times quicker), and the player shows the same numbers at once ({@link #matrix}). They were fitted to the first
 * version's {@code colorbalance} and {@code curves} chains, within 1 to 2% (Faded exactly).</p>
 */
public final class LookFilters {

    private LookFilters() {}

    /** Full strength: brightness gain and offset, blue-yellow gain and offset, red-green gain and offset (0..1 scale). */
    private static double[] full(String id) {
        switch (id) {
            case QuickEdits.LOOK_BW: return new double[]{1, 0, 0, 0, 0, 0};
            case QuickEdits.LOOK_WARM: return new double[]{0.9889, 0.0116, 1.0629, -0.0250, 1.0685, 0.0222};
            case QuickEdits.LOOK_COOL: return new double[]{1.0065, -0.0020, 0.9468, 0.0210, 0.9480, -0.0059};
            case QuickEdits.LOOK_FILM: return new double[]{0.8839, 0.0594, 0.7764, -0.0183, 0.7764, 0.0118};
            case QuickEdits.LOOK_PUNCHY: return new double[]{1.18, -0.18 * 0.509, 1.4, 0, 1.4, 0};
            case QuickEdits.LOOK_FADED: return new double[]{0.78, 0.14, 0.546, 0, 0.546, 0};
            default: return null;
        }
    }

    /** The look's six numbers at this strength, or null when {@code id} is not a look. */
    public static double[] yuv(String id, double amount) {
        double[] k = full(id);
        if (k == null) return null;
        double a = Math.max(0.0, Math.min(1.0, amount));
        for (int i = 0; i < 6; i += 2) {
            k[i] = 1 + (k[i] - 1) * a;
            k[i + 1] *= a;
        }
        return k;
    }

    /** The FFmpeg filter chain for a look, or null when {@code id} is not one. */
    public static String of(String id, double amount) {
        double[] k = yuv(id, amount);
        if (k == null) return null;
        double a = Math.max(0.0, Math.min(1.0, amount));
        String mid = "(minval+maxval)/2";
        String f = "lutyuv=y='clip((val-minval)*" + n4(k[0]) + "+minval+(maxval-minval)*" + n4(k[1]) + "+0.5,minval,maxval)'"
                + ":u='clip((val-" + mid + ")*" + n4(k[2]) + "+" + mid + "+(maxval-minval)*" + n4(k[3]) + "+0.5,minval,maxval)'"
                + ":v='clip((val-" + mid + ")*" + n4(k[4]) + "+" + mid + "+(maxval-minval)*" + n4(k[5]) + "+0.5,minval,maxval)'";
        String more = finish(id);
        if (QuickEdits.LOOK_FILM.equals(id)) f += ",noise=alls=" + Math.round(8 * a) + ":allf=t";
        else if (more != null) f += ",unsharp=5:5:" + n(0.4 * a);
        return f;
    }

    /** What the saved video gets that the live picture can't show, in a few words, or null. */
    public static String finish(String id) {
        return QuickEdits.LOOK_FILM.equals(id) ? "fine grain" : QuickEdits.LOOK_PUNCHY.equals(id) ? "a touch of sharpening" : null;
    }

    // red-green-blue to brightness, blue-yellow and red-green (HD video's own weights), and back
    private static final double R = 0.2126, G = 0.7152, B = 0.0722, CB = 2 * (1 - B), CR = 2 * (1 - R);

    /**
     * The same six numbers as a colour matrix for the player: rows red, green, blue; columns red, green, blue and what
     * is added (0..1).
     */
    static double[] matrix(double[] k) {
        double[] out = new double[12];
        double[][] in = {{R, G, B, 0}, {-R / CB, -G / CB, (1 - B) / CB, 0}, {(1 - R) / CR, -G / CR, -B / CR, 0}};
        for (int c = 0; c < 4; c++) {
            double y = in[0][c] * k[0], u = in[1][c] * k[2], v = in[2][c] * k[4];
            if (c == 3) { y = k[1]; u = k[3]; v = k[5]; }
            out[c] = y + CR * v;
            out[4 + c] = y - (B * CB * u + R * CR * v) / G;
            out[8 + c] = y + CB * u;
        }
        return out;
    }

    /** {@code m} then {@code n}, both as {@link #matrix} makes them. */
    static double[] then(double[] m, double[] n) {
        double[] o = new double[12];
        for (int r = 0; r < 3; r++) for (int c = 0; c < 4; c++) {
            double v = c == 3 ? n[r * 4 + 3] : 0;
            for (int i = 0; i < 3; i++) v += n[r * 4 + i] * m[i * 4 + c];
            o[r * 4 + c] = v;
        }
        return o;
    }

    private static String n4(double v) { return "(" + String.format(Locale.ROOT, "%.4f", v) + ")"; }

    static String n(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        if (s.equals("-0.000")) s = "0.000";
        return s;
    }
}
