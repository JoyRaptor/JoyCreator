package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The shape a project's film comes out in, as it is saved: "original", a shape such as "9_16", or a size of its own such
 * as "custom_1080_1920". Plain sums, so the editor, the export and the bench all ask here.
 */
public final class CanvasShape {

    public static final String ORIGINAL = "original";
    private static final String CUSTOM = "custom_";
    /** In the order they are offered. */
    private static final int[][] SHAPES = {{16, 9}, {9, 16}, {1, 1}, {4, 3}, {3, 4}, {4, 5}, {21, 9}};

    private CanvasShape() {}

    /** The saved words for a size of one's own. */
    @NonNull
    public static String custom(int w, int h) {
        return CUSTOM + w + "_" + h;
    }

    public static boolean isCustom(@NonNull String shape) {
        return shape.startsWith(CUSTOM);
    }

    /** The size in "custom_W_H", or null when it says no such thing. */
    @Nullable
    public static int[] customSize(@NonNull String shape) {
        return isCustom(shape) ? pair(shape.substring(CUSTOM.length())) : null;
    }

    /** Width and height of "9_16", or null when it is not one of the shapes offered. */
    @Nullable
    public static int[] ratio(@NonNull String shape) {
        int[] asked = pair(shape.replace(':', '_'));   // Joybot stored "9:16" until 12-24: those films exported in the source's shape
        if (asked == null) return null;
        for (int[] one : SHAPES) {
            if (one[0] == asked[0] && one[1] == asked[1]) return asked;
        }
        return null;
    }

    @Nullable
    private static int[] pair(String s) {
        String[] two = s.split("_");
        if (two.length != 2) return null;
        try {
            int w = Integer.parseInt(two[0]), h = Integer.parseInt(two[1]);
            return w > 0 && h > 0 ? new int[]{w, h} : null;
        } catch (NumberFormatException notNumbers) {
            return null;
        }
    }

    /**
     * How many pixels the film gets, by {@link FilmSize}'s rule (STU-g1): a typed size is itself, a shape keeps the
     * source's shorter side raised to a standard step, a film left in its own shape keeps the source's size.
     */
    @NonNull
    public static int[] pixels(@NonNull String shape, int sourceW, int sourceH) {
        return FilmSize.of(shape, sourceW, sourceH);
    }

    public static int even(int px) {
        return px / 2 * 2;
    }
}
