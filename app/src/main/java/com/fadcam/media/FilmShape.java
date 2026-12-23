package com.fadcam.media;

import java.util.ArrayList;
import java.util.List;

/**
 * The shape and size a camera take is filmed in, chosen from what the camera itself offers. Plain Java, so the page that
 * shows the choice and the recorder that films it share one answer. Sizes are {width, height} as the camera names them:
 * the long side first.
 */
public final class FilmShape {
    private FilmShape() {}

    public enum Shape {WIDE, CLASSIC, SQUARE, FULL}

    /** How far two proportions may differ and still be one shape (1088 lines for 1080, a phone's odd pixel). */
    private static final float SAME = 0.025f;
    /** The short sides people know by name: 8K, 4K, 2K, FHD, HD, SD. */
    private static final int[] KNOWN = {4320, 2160, 1440, 1080, 720, 480};
    /** Nothing smaller is worth a button; an older choice of one still films. */
    private static final int LEAST = 480, MOST = 4320;

    /** Long side over short side. For FULL the phone's own screen. */
    public static float ratio(Shape s, int screenW, int screenH) {
        switch (s) {
            case WIDE: return 16f / 9f;
            case CLASSIC: return 4f / 3f;
            case SQUARE: return 1f;
            default: return Math.max(screenW, screenH) / (float) Math.max(1, Math.min(screenW, screenH));
        }
    }

    private static boolean same(float a, float b) {
        return Math.abs(a - b) <= SAME * b;
    }

    private static float ratio(int[] s) {
        return Math.max(s[0], s[1]) / (float) Math.max(1, Math.min(s[0], s[1]));
    }

    private static int side(int[] s) {
        return Math.min(s[0], s[1]);
    }

    /** The shape of a size, or null when it is none of ours. A phone whose screen is 16:9 has no shape of its own. */
    public static Shape of(int w, int h, int screenW, int screenH) {
        float r = ratio(new int[]{w, h});
        for (Shape s : new Shape[]{Shape.WIDE, Shape.CLASSIC, Shape.SQUARE, Shape.FULL}) {
            if (same(r, ratio(s, screenW, screenH))) return s;
        }
        return null;
    }

    /** What the camera offers in this shape, biggest first, one size for each named quality; else the biggest odd one. */
    public static List<int[]> sizes(List<int[]> offered, Shape shape, int screenW, int screenH) {
        List<int[]> out = new ArrayList<>();
        int[] odd = null;
        for (int[] s : offered) {
            if (of(s[0], s[1], screenW, screenH) != shape || side(s) < LEAST || side(s) > MOST) continue;
            if (odd == null || side(s) > side(odd)) odd = s;
        }
        for (int q : KNOWN) {
            int[] best = null;
            for (int[] s : offered) {
                if (of(s[0], s[1], screenW, screenH) != shape || Math.abs(side(s) - q) > 8) continue;
                if (best == null || Math.abs(side(s) - q) < Math.abs(side(best) - q)) best = s;
            }
            if (best != null) out.add(best);
        }
        if (out.isEmpty() && odd != null) out.add(odd);
        return out;
    }

    /** Another shape at the quality now chosen, or the nearest quality that shape has; null when the camera has none. */
    public static int[] in(List<int[]> offered, Shape shape, int shortSide, int screenW, int screenH) {
        int[] best = null;
        for (int[] s : sizes(offered, shape, screenW, screenH)) {
            if (best == null || Math.abs(side(s) - shortSide) < Math.abs(side(best) - shortSide)) best = s;
        }
        return best;
    }

    /**
     * What is filmed when this size is asked of this camera: the size itself when the camera has it; else the same shape
     * at the nearest quality, else the nearest shape. Asking a camera for a size it lacks gives a stretched film.
     */
    public static int[] fit(List<int[]> offered, int w, int h) {
        int[] asked = {w, h}, best = null;
        if (offered == null || offered.isEmpty()) return asked;
        for (int[] s : offered) if (s[0] == w && s[1] == h) return s;
        double cost = 0;
        for (int[] s : offered) {
            double shape = same(ratio(s), ratio(asked)) ? 0 : 1 + Math.abs(ratio(s) - ratio(asked)) * 10;
            double c = shape * 100 + Math.abs(Math.log(side(s) / (double) side(asked)));
            if (best == null || c < cost) {
                best = s;
                cost = c;
            }
        }
        return best;
    }

    /** {across, down}: how much of the sensor's own picture this size keeps, 1 for all of it. A camera cuts in the middle. */
    public static float[] keeps(int sensorW, int sensorH, int w, int h) {
        if (sensorW <= 0 || sensorH <= 0) return new float[]{1f, 1f};
        float sensor = sensorW / (float) sensorH, film = w / (float) h;
        return film > sensor ? new float[]{1f, sensor / film} : new float[]{film / sensor, 1f};
    }

    /** The whole picture, give or take a line or two. */
    public static boolean whole(int sensorW, int sensorH, int w, int h) {
        float[] k = keeps(sensorW, sensorH, w, h);
        return k[0] * k[1] > 0.97f;
    }

    /** The film as it is watched: upright is taller than wide. */
    public static int[] watched(int w, int h, boolean upright) {
        int l = Math.max(w, h), s = Math.min(w, h);
        return upright ? new int[]{s, l} : new int[]{l, s};
    }
}
