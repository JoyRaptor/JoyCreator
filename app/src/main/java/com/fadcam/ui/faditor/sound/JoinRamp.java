package com.fadcam.ui.faditor.sound;

/** How loud a piece is just after a join and just before one ({@link SoftJoin}): the export's step and the preview's lanes both ask here. */
public final class JoinRamp {
    private JoinRamp() { }

    /** 0 at the join, 1 once {@code inMs} is past or {@code outMs} is still to come. */
    public static float gain(long frame, int rate, long inMs, long outMs, long lengthMs) { return at(frame, rate, inMs, outMs, lengthMs * rate / 1000.0); }

    /** The same with the length in samples. */
    public static float at(long frame, int rate, long inMs, long outMs, double length) {
        double g = 1.0, in = inMs * rate / 1000.0, out = outMs * rate / 1000.0;
        if (inMs > 0L && frame < in) g = frame / in;
        if (outMs > 0L && frame > length - out && frame < length) g = Math.min(g, (length - frame) / out);
        return (float) Math.max(0.0, g);     // past its length it is carried on for a moment while something else is opened: as loud as it was
    }

    /** Whether any of {@code n} samples from {@code frame} on is touched. */
    public static boolean touches(long frame, int n, int rate, long inMs, long outMs, double length) {
        return inMs > 0L && frame < inMs * rate / 1000.0 || outMs > 0L && frame + n > length - outMs * rate / 1000.0 && frame < length;
    }
}
