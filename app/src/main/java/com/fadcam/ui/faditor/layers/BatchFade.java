package com.fadcam.ui.faditor.layers;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-select fade (STU-F4): one fade length applied to every selected object. Pure logic, no
 * Android: the editor reads each object's length and current fades, asks for a plan, applies the
 * plan inside ONE undo step and can reverse it from the recorded "before" values.
 *
 * Rule: a fade never runs past half the object's length (so in + out never overlap). An object
 * with no length is left alone.
 */
public final class BatchFade {
    public enum Side { IN, OUT, BOTH }

    /** What to do to one object; {@code changed()} is false when nothing would move. */
    public static final class Change {
        public final int index;
        public final long beforeIn, beforeOut, afterIn, afterOut;

        Change(int index, long beforeIn, long beforeOut, long afterIn, long afterOut) {
            this.index = index;
            this.beforeIn = beforeIn;
            this.beforeOut = beforeOut;
            this.afterIn = afterIn;
            this.afterOut = afterOut;
        }

        public boolean changed() { return beforeIn != afterIn || beforeOut != afterOut; }
    }

    private BatchFade() {}

    public static List<Change> plan(long[] durationsMs, long[] curIn, long[] curOut, Side side, long fadeMs) {
        long want = Math.max(0L, fadeMs);
        List<Change> out = new ArrayList<>(durationsMs.length);
        for (int i = 0; i < durationsMs.length; i++) {
            long dur = durationsMs[i];
            long bi = curIn[i], bo = curOut[i];
            if (dur <= 0) { out.add(new Change(i, bi, bo, bi, bo)); continue; }
            long half = dur / 2;
            long ai = side == Side.OUT ? bi : want;
            long ao = side == Side.IN ? bo : want;
            out.add(new Change(i, bi, bo, Math.min(ai, half), Math.min(ao, half)));
        }
        return out;
    }

    public static boolean anyChanged(List<Change> plan) {
        for (Change c : plan) if (c.changed()) return true;
        return false;
    }
}
