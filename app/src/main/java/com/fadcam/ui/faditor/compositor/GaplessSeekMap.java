package com.fadcam.ui.faditor.compositor;

/**
 * Resolves a clip-relative seek to a playlist window and a window-local position (pure, so it is tested without a player).
 *
 * <p>The editor hands {@code seekInClip} a position in SOURCE time (timeline time x the clip's speed), and the player's
 * window-local position is source time too. The windows' lengths are timeline time, so each window is measured here in
 * source time (start and length x its speed). Reading the position as timeline time clamped a tap in the second half of
 * a 2x clip to the middle (STU-5 D10). At 1x nothing changes.</p>
 */
public final class GaplessSeekMap {
    private GaplessSeekMap() {}

    private static double factor(float speed) { return speed > 0f ? speed : 1f; }

    /**
     * @param visualStart each window's offset within its clip, timeline ms
     * @param visualLen   each window's length, timeline ms
     * @param speed       each window's playback speed
     * @param first       first window of the clip's run
     * @param last        last window of the clip's run
     * @param pos         seek position, source ms, 0-based across the clip's windows
     * @return {window index, window-local source ms}
     */
    public static int[] resolve(long[] visualStart, long[] visualLen, float[] speed, int first, int last, long pos) {
        long clamped = Math.max(0L, pos);
        for (int i = first; i <= last; i++) {
            double f = factor(speed[i]);
            long srcStart = Math.round(visualStart[i] * f);
            long srcLen = Math.round(visualLen[i] * f);
            if (clamped < srcStart + srcLen || i == last) {
                long local = Math.max(0L, Math.min(clamped - srcStart, srcLen));
                return new int[]{i, (int) local};
            }
        }
        return new int[]{last, 0};
    }

    /**
     * The inverse of {@link #resolve}: window {@code w}'s local source position {@code local} as the clip-relative
     * SOURCE position {@code seekInClip} takes back. Its start is measured in source time as {@code resolve} measures
     * it. STU-8e (12-16): the engine added the window's TIMELINE start to the source local, so a resume inside the
     * second or later pass of a sped-up loop (after an export, an engine rebuild) went back to the wrong place: at 2x,
     * half a pass early.
     */
    public static long positionOf(long visualStart, float speed, long local) {
        return Math.round(visualStart * factor(speed)) + Math.max(0L, local);
    }
}
