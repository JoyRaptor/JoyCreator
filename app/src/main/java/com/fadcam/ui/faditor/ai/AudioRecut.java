package com.fadcam.ui.faditor.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * W1-P006: the rules for cutting one sound clip into kept pieces, played in a new order.
 * The {@code RECUT_AUDIO_CLIP} EditScript op checks a proposal with {@link #check} before it
 * touches anything; the pieces then sit end to end from where the clip started.
 *
 * <p>Android-free so the rules are tested off-device ({@code tools/jvm-harness/AudioRecutTest}).</p>
 */
public final class AudioRecut {

    /** A piece shorter than this is a slip of the boundary, not something worth keeping. */
    public static final long MIN_PIECE_MS = 100;

    private AudioRecut() { }

    /**
     * Why these pieces cannot recut a clip trimmed to {@code [inMs, outMs]}, or null when they can.
     * Each piece is {@code {startMs, endMs}} in the SOURCE file's time, listed in play order.
     * Pieces may come in any order but must not overlap each other (a sound is never doubled by
     * a recut), and every one must lie inside the clip's trim.
     */
    @Nullable
    public static String check(long inMs, long outMs, @Nullable List<long[]> pieces) {
        if (pieces == null || pieces.isEmpty()) return "pieces must list at least one {startMs,endMs}";
        for (int i = 0; i < pieces.size(); i++) {
            long[] p = pieces.get(i);
            if (p == null || p.length < 2) return "piece " + i + " needs startMs and endMs";
            if (p[0] < inMs || p[1] > outMs) {
                return "piece " + i + " [" + p[0] + "," + p[1] + "] is outside the clip's trim ["
                        + inMs + "," + outMs + "]";
            }
            if (p[1] - p[0] < MIN_PIECE_MS) {
                return "piece " + i + " is shorter than " + MIN_PIECE_MS + " ms";
            }
            for (int j = 0; j < i; j++) {
                long[] q = pieces.get(j);
                if (p[0] < q[1] && q[0] < p[1]) return "pieces " + j + " and " + i + " overlap";
            }
        }
        return null;
    }

    /** True when the pieces are exactly the whole trim in source order: nothing to do. */
    public static boolean isWholeClip(long inMs, long outMs, @NonNull List<long[]> pieces) {
        return pieces.size() == 1 && pieces.get(0)[0] == inMs && pieces.get(0)[1] == outMs;
    }
}
