package com.fadcam.ui.player.edit;

import java.util.Locale;

/**
 * Black and white and the five colour grades of the player toolkit (PTK-7: Warm, Cool, Film, Punchy, Faded) as
 * FFmpeg filters, each scaled by how strong it is ({@code amount} 0..1, the chat's slider). Pure.
 */
public final class LookFilters {

    private LookFilters() {}

    /** The filter chain for a look, or null when {@code id} is not one. */
    public static String of(String id, double amount) {
        double a = Math.max(0.0, Math.min(1.0, amount));
        switch (id) {
            case QuickEdits.LOOK_BW:
                return "hue=s=" + n(1.0 - a);
            case QuickEdits.LOOK_WARM:
                return "colorbalance=rs=" + n(0.12 * a) + ":gs=" + n(0.03 * a) + ":bs=" + n(-0.12 * a)
                        + ":rm=" + n(0.08 * a) + ":bm=" + n(-0.08 * a) + ":rh=" + n(0.05 * a) + ":bh=" + n(-0.05 * a)
                        + ",eq=saturation=" + n(1.0 + 0.08 * a);
            case QuickEdits.LOOK_COOL:
                return "colorbalance=rs=" + n(-0.10 * a) + ":bs=" + n(0.12 * a) + ":rm=" + n(-0.06 * a)
                        + ":bm=" + n(0.10 * a) + ":bh=" + n(0.05 * a)
                        + ",eq=saturation=" + n(1.0 - 0.05 * a);
            case QuickEdits.LOOK_FILM:
                return "curves=all='0/" + n(0.06 * a) + " 0.5/0.5 1/" + n(1.0 - 0.06 * a) + "'"
                        + ",colorbalance=rs=" + n(0.05 * a) + ":bs=" + n(-0.04 * a) + ":rh=" + n(0.04 * a)
                        + ":bh=" + n(-0.06 * a)
                        + ",eq=saturation=" + n(1.0 - 0.12 * a)
                        + ",noise=alls=" + Math.round(8 * a) + ":allf=t";
            case QuickEdits.LOOK_PUNCHY:
                return "eq=contrast=" + n(1.0 + 0.18 * a) + ":saturation=" + n(1.0 + 0.4 * a)
                        + ",unsharp=5:5:" + n(0.4 * a);
            case QuickEdits.LOOK_FADED:
                return "curves=all='0/" + n(0.14 * a) + " 1/" + n(1.0 - 0.08 * a) + "'"
                        + ",eq=saturation=" + n(1.0 - 0.3 * a);
            default:
                return null;
        }
    }

    static String n(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        if (s.equals("-0.000")) s = "0.000";
        return s;
    }
}
