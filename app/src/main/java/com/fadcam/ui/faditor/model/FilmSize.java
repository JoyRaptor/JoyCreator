package com.fadcam.ui.faditor.model;

/**
 * The film's size in pixels (STU-g1, 12-29). One place answers "how big is this film" for the export, the Film shape
 * sheet, the crop bar and the export sheet, so what is written on screen is what the file gets. Pure Java.
 *
 * <p>The owner, 12-27: "I cropped a video in studio to 16:9 and now I don't know what my projects dimensions are in
 * pixels or how to make sure it's standard 16:9". Until then a shape kept the first clip's LONGER side, so a 1440 x 1080
 * clip in a 16:9 film gave 1440 x 810, a size no one names. Now a shape keeps the clip's SHORTER side, raised to the
 * next standard step: the same clip gives 1920 x 1080, and nothing of the clip is thrown away.</p>
 */
public final class FilmSize {

    /** The short sides people know by name: 360p, 480p, 720p, 1080p, 1440p, 2160p (4K). */
    private static final int[] STANDARD = {360, 480, 720, 1080, 1440, 2160};

    private static final String CUSTOM = "custom_";

    private FilmSize() {}

    /** {@code {w, h}} of a shape key such as "16_9" (or "16:9", as Joybot stored it until 12-24); null for any other. */
    public static int[] ratio(String preset) {
        if (preset == null) return null;
        switch (preset.replace(':', '_')) {
            case "16_9": return new int[]{16, 9};
            case "9_16": return new int[]{9, 16};
            case "1_1":  return new int[]{1, 1};
            case "4_3":  return new int[]{4, 3};
            case "3_4":  return new int[]{3, 4};
            case "4_5":  return new int[]{4, 5};
            case "21_9": return new int[]{21, 9};
            default:     return null;
        }
    }

    /** The typed size of a "custom_W_H" key, or null. */
    public static int[] custom(String preset) {
        if (preset == null || !preset.startsWith(CUSTOM)) return null;
        String[] parts = preset.substring(CUSTOM.length()).split("_");
        if (parts.length != 2) return null;
        try {
            int w = Integer.parseInt(parts[0]), h = Integer.parseInt(parts[1]);
            return w > 0 && h > 0 ? new int[]{w, h} : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The film's size for a shape, from the first clip's size. A typed size is itself; "original" (or an unknown key)
     * is the clip's own; a ratio keeps the clip's shorter side, raised to the next standard step, and takes the other
     * side from the ratio. Both sides even, as video encoders need.
     */
    public static int[] of(String preset, int srcW, int srcH) {
        int[] typed = custom(preset);
        if (typed != null) return new int[]{typed[0] / 2 * 2, typed[1] / 2 * 2};
        int[] r = ratio(preset);
        if (r == null) return new int[]{srcW, srcH};
        int side = standardSide(Math.min(srcW, srcH));
        int w = r[0] >= r[1] ? Math.round((float) side * r[0] / r[1]) : side;
        int h = r[0] >= r[1] ? side : Math.round((float) side * r[1] / r[0]);
        return new int[]{w / 2 * 2, h / 2 * 2};
    }

    /** {@code side} raised to the next standard step. Left alone under the smallest step and over the largest. */
    static int standardSide(int side) {
        if (side < STANDARD[0]) return Math.max(0, side);
        for (int s : STANDARD) if (side <= s) return s;
        return side;
    }

    /**
     * {@code dims} made smaller (never bigger) to fit an export size, shape kept, sides even. Portrait 1080p is
     * 1080 x 1920. Moved as it was from {@code ExportManager.capDimsToExportResolution}.
     */
    public static int[] capped(int[] dims, ExportSettings.Resolution res) {
        if (dims == null || res == null || res == ExportSettings.Resolution.ORIGINAL) return dims;
        final int capLong;
        final int capShort;
        switch (res) {
            case FHD_1080P: capLong = 1920; capShort = 1080; break;
            case HD_720P:   capLong = 1280; capShort = 720;  break;
            case SD_480P:   capLong = 854;  capShort = 480;  break;
            default:        return dims;
        }
        int w = dims[0];
        int h = dims[1];
        if (w <= 0 || h <= 0) return dims;
        int longEdge = Math.max(w, h);
        int shortEdge = Math.min(w, h);
        float scale = Math.min(1f,
                Math.min((float) capLong / longEdge, (float) capShort / shortEdge));
        if (scale >= 1f) return dims; // already within the cap: never upscale
        int outW = Math.max(2, Math.round(w * scale / 2f) * 2);
        int outH = Math.max(2, Math.round(h * scale / 2f) * 2);
        return new int[]{outW, outH};
    }

    /** "1920 × 1080". */
    public static String text(int w, int h) {
        return w + " \u00d7 " + h;
    }

    /** What people call this size ("Full HD", "HD", "4K"), or "" when it has no common name. Upright sizes too. */
    public static String name(int w, int h) {
        int big = Math.max(w, h), small = Math.min(w, h);
        if (big == 3840 && small == 2160) return "4K";
        if (big == 1920 && small == 1080) return "Full HD";
        if (big == 1280 && small == 720) return "HD";
        return "";
    }

    /** "16:9" when the size is one of the named shapes (to a pixel's rounding), else "". */
    public static String shape(int w, int h) {
        if (w <= 0 || h <= 0) return "";
        int[][] named = {{16, 9}, {9, 16}, {1, 1}, {4, 3}, {3, 4}, {4, 5}, {21, 9}};
        for (int[] r : named) {
            if (Math.abs((long) w * r[1] - (long) h * r[0]) <= Math.max(r[0], r[1])) return r[0] + ":" + r[1];
        }
        return "";
    }
}
