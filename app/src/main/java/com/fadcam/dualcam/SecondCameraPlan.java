package com.fadcam.dualcam;

import com.fadcam.fadrec.encoding.WebcamSegments;

import java.util.Collection;
import java.util.List;

/**
 * Front and back at once as two files that Studio offers as layers (FOLD-1, SHELL-53): the main camera
 * records the whole frame, the second camera its own file beside it. The choosing rules, plain Java.
 */
public final class SecondCameraPlan {

    private static final int WIDE = 1280;
    private static final int TALL = 720;

    private SecondCameraPlan() {}

    /** Two files only if chosen and both cameras really run together. */
    public static boolean wanted(boolean chosen, boolean takingTurns, boolean noSecondCamera) {
        return chosen && !takingTurns && !noSecondCamera;
    }

    /** The second file's size: the main film's shape at 720 lines or the nearest under it; else as below. */
    public static int[] pickSize(List<int[]> offered, int filmW, int filmH) {
        float shape = filmW / (float) filmH;
        int[] best = null;
        for (int[] s : offered) {
            if (Math.abs(s[0] / (float) s[1] - shape) > 0.025f * shape || s[1] > TALL) continue;
            if (best == null || s[1] > best[1]) best = s;
        }
        return best != null && best[1] >= 480 ? best : pickSize(offered);
    }

    /** The second file's size from what the camera offers: 720p, else the largest under it, else the smallest. */
    public static int[] pickSize(List<int[]> offered) {
        int[] under = null;
        int[] smallest = null;
        for (int[] s : offered) {
            if (s[0] == WIDE && s[1] == TALL) return s;
            long area = (long) s[0] * s[1];
            if (area <= (long) WIDE * TALL && (under == null || area > (long) under[0] * under[1])) under = s;
            if (smallest == null || area < (long) smallest[0] * smallest[1]) smallest = s;
        }
        return under != null ? under : smallest;
    }

    /** Named like a screen recording's webcam file, so Studio offers the two as a pair. */
    public static String fileName(String mainFileName, boolean readable) {
        return WebcamSegments.siblingName(mainFileName, readable);
    }

    /** @param sure the phone says these two run together */
    public record Pair(String front, String back, boolean sure) { }

    /** The phone's own first two when they run together or nobody knows better; else the first two that do. */
    public static Pair pair(List<String> fronts, List<String> backs, Collection<? extends Collection<String>> together) {
        if (fronts.isEmpty() || backs.isEmpty()) return null;
        for (String back : backs) {
            for (String front : fronts) {
                for (Collection<String> set : together) if (set.contains(front) && set.contains(back)) return new Pair(front, back, true);
            }
        }
        return new Pair(fronts.get(0), backs.get(0), false);
    }
}
