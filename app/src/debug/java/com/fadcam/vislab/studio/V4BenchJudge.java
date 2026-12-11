package com.fadcam.vislab.studio;

/**
 * DEBUG ONLY. The V4 device check's plan and verdict (SpriteSpeedBenchActivity), kept free of Android so
 * tools/jvm-harness can test it (run-sprite-v4bench.sh): which moments the preview is asked for and in what order,
 * which sprite frame a read-back colour is, and how many moments disagree with the export.
 */
public final class V4BenchJudge {
    private V4BenchJudge() {}

    /** The export's frame rate and length: 8 s at 30 fps, frame 0 included. */
    public static final int FPS = 30, EXPORT_FRAMES = 8 * FPS + 1;
    /** A read-back colour further than this (summed RGB distance) from every frame's colour is "no frame". */
    public static final int MAX_COLOUR_DISTANCE = 60;

    /** The timeline moment of export frame {@code i}, in ms, as Media3's microsecond stamps give it. */
    public static long momentMs(int i) {
        return (long) i * 1_000_000L / FPS / 1000L;
    }

    /**
     * Export frames the preview is sent to, in this order: 40 random jumps, a reverse scrub of 20 frames
     * (150 down to 131), then 20 frames played forward (60 to 79). Never the same frame twice in a row (the preview
     * would answer from what it has and never call back).
     */
    public static int[] previewOrder(long seed) {
        int[] out = new int[80];
        java.util.Random r = new java.util.Random(seed);
        int n = 0, last = -1;
        while (n < 40) {
            int f = r.nextInt(EXPORT_FRAMES);
            if (f == last) continue;
            out[n++] = last = f;
        }
        for (int f = 150; f > 130; f--) out[n++] = f;
        for (int f = 60; f < 80; f++) out[n++] = f;
        return out;
    }

    /** The frame whose reference colour {@code argb} is nearest, or -1 when none is near enough. */
    public static int nearest(int argb, int[] refs) {
        int best = -1, bestD = Integer.MAX_VALUE;
        for (int i = 0; i < refs.length; i++) {
            int d = distance(argb, refs[i]);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return bestD <= MAX_COLOUR_DISTANCE ? best : -1;
    }

    /** Summed absolute RGB difference. */
    public static int distance(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255))
                + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255))
                + Math.abs((a & 255) - (b & 255));
    }

    /** True when every reference colour is told apart from every other (a frame cannot pass for another). */
    public static boolean distinct(int[] refs) {
        for (int i = 0; i < refs.length; i++)
            for (int j = i + 1; j < refs.length; j++)
                if (distance(refs[i], refs[j]) <= 2 * MAX_COLOUR_DISTANCE) return false;
        return true;
    }

    /**
     * Moments where the preview showed another frame than the export at the same moment. {@code preview[k]} is
     * the frame shown after the jump to {@code order[k]}; a -1 on either side (no frame read) counts as a mismatch.
     */
    public static int mismatches(int[] export, int[] order, int[] preview) {
        int bad = 0;
        for (int k = 0; k < order.length; k++) {
            int e = export[order[k]], p = preview[k];
            if (e < 0 || p < 0 || e != p) bad++;
        }
        return bad;
    }

    /** How many different frames the export showed (a sprite stuck on one frame would prove nothing). */
    public static int framesSeen(int[] export, int n) {
        boolean[] seen = new boolean[Math.max(1, n)];
        int count = 0;
        for (int e : export) {
            if (e >= 0 && e < seen.length && !seen[e]) {
                seen[e] = true;
                count++;
            }
        }
        return count;
    }
}
