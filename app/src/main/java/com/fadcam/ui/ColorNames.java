package com.fadcam.ui;

/**
 * Puts a plain colour word on a swatch so its hover label and spoken name say more than "colour".
 * Pure Java (no Android), pinned by {@code tools/jvm-harness/run-colornames.sh}. The app maps the family number to
 * the {@code color_family_names} string array, in this order.
 */
public final class ColorNames {
    private ColorNames() {}

    public static final int RED = 0, ORANGE = 1, YELLOW = 2, GREEN = 3, TEAL = 4, BLUE = 5, PURPLE = 6, PINK = 7,
            BROWN = 8, GREY = 9, BLACK = 10, WHITE = 11, COUNT = 12;

    /** Which colour word fits {@code argb} (alpha ignored). */
    public static int family(int argb) {
        float r = ((argb >> 16) & 255) / 255f, g = ((argb >> 8) & 255) / 255f, b = (argb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f, d = max - min;
        float s = d == 0 ? 0 : d / (1f - Math.abs(2f * l - 1f));
        if (l < 0.08f) return BLACK;
        if (l > 0.93f) return WHITE;
        if (s < 0.25f) return GREY;
        float h;
        if (max == r) h = ((g - b) / d + 6f) % 6f;
        else if (max == g) h = (b - r) / d + 2f;
        else h = (r - g) / d + 4f;
        h *= 60f;
        if ((h < 45f || h >= 345f) && l < 0.38f && s < 0.6f) return BROWN;   // muted dark warm = brown; a vivid dark red stays red
        if (h < 15f || h >= 345f) return l > 0.75f ? PINK : RED;
        if (h < 37f) return ORANGE;
        if (h < 70f) return YELLOW;
        if (h < 165f) return GREEN;
        if (h < 195f) return TEAL;
        if (h < 255f) return BLUE;
        if (h < 300f) return PURPLE;
        return PINK;
    }
}
