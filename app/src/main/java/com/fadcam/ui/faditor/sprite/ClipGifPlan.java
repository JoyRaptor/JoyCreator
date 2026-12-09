package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * A saved sprite clip as the frames of a small moving GIF (W1-P057): which cell each GIF frame
 * shows, how long it stays, and whether it loops.
 *
 * <p>Pure on purpose. The order comes from {@link SequenceTiming#cycleOrder}, the same order the
 * clip chip and the timeline play, so the GIF a person sends shows exactly the clip they saw:
 * ping-pong mirrors without repeating its ends, every frame keeps its hold, "once" plays once.</p>
 */
public final class ClipGifPlan {
    /** Longest side of the GIF, in pixels: small enough to send, big enough to read. */
    public static final int MAX_SIDE = 240;

    @NonNull public final int[] cells;
    @NonNull public final int[] delaysMs;
    /** GifEncoder's loop count: 0 loops forever, -1 plays once. */
    public final int loopCount;

    private ClipGifPlan(@NonNull int[] cells, @NonNull int[] delaysMs, int loopCount) {
        this.cells = cells;
        this.delaysMs = delaysMs;
        this.loopCount = loopCount;
    }

    /**
     * @param frames  the clip's cells, in order (nulls draw cell 0, as the chip does)
     * @param weights each frame's hold in ticks (null = all 1)
     * @param fps     ticks per second; the sheet's own rate when the clip has none
     * @param type    "loop", "pingpong" or "once" (null = loop)
     */
    @NonNull
    public static ClipGifPlan of(@NonNull List<Integer> frames, @Nullable List<Integer> weights,
                                 float fps, @Nullable String type) {
        int n = frames.size();
        int[][] order = SequenceTiming.cycleOrder(weights, n, type);
        int[] idx = order[0], w = order[1];
        float rate = SequenceTiming.clampFps(fps);
        int[] cells = new int[idx.length];
        int[] delays = new int[idx.length];
        for (int k = 0; k < idx.length; k++) {
            Integer c = frames.get(idx[k]);
            cells[k] = c == null ? 0 : c;
            delays[k] = Math.max(1, Math.round(w[k] * 1000f / rate));
        }
        return new ClipGifPlan(cells, delays, "once".equals(type) ? -1 : 0);
    }

    /** GIF size for a cell of this width/height ratio, longest side {@code maxSide}. */
    @NonNull
    public static int[] size(float aspect, int maxSide) {
        float a = aspect > 0f && !Float.isNaN(aspect) && !Float.isInfinite(aspect) ? aspect : 1f;
        int w, h;
        if (a >= 1f) { w = maxSide; h = Math.round(maxSide / a); }
        else { h = maxSide; w = Math.round(maxSide * a); }
        return new int[]{Math.max(1, w), Math.max(1, h)};
    }

    /** A file name made from the clip's name: letters, digits, dashes; never empty. */
    @NonNull
    public static String fileName(@Nullable String clipName) {
        String s = clipName == null ? "" : clipName.trim().replaceAll("[^A-Za-z0-9 _-]", "")
                .replaceAll("\\s+", "-");
        if (s.length() > 40) s = s.substring(0, 40);
        return (s.isEmpty() ? "clip" : s) + ".gif";
    }
}
