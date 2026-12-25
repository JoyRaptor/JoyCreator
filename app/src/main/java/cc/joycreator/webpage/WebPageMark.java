package cc.joycreator.webpage;

import java.util.ArrayList;
import java.util.List;

/** The marker drawn over a sentence, line after line, as a hand would: the same at the same moment on screen and in a film. */
public final class WebPageMark {

    /** How long the whole sentence takes. */
    public static final long SWEEP_MS = 700L;
    /** See-through yellow: the words stay readable on a light page and a dark one. */
    public static final int COLOUR = 0x66FFE11A;

    private WebPageMark() { }

    /**
     * The marked part of lines {@code boxes} ({x, y, w, h}) at {@code localMs} when the marking begins at {@code fromMs}:
     * {left, top, right, bottom} each, none before it begins. {@code rtl}: from right to left.
     */
    public static List<float[]> at(List<int[]> boxes, boolean rtl, long fromMs, long localMs) {
        List<float[]> out = new ArrayList<>();
        if (localMs < fromMs) return out;
        float t = Math.min(1f, (localMs - fromMs) / (float) SWEEP_MS);
        t = t * t * (3f - 2f * t);
        float left = 0;
        for (int[] b : boxes) left += b[2];
        left *= t;
        for (int[] b : boxes) {
            float w = t >= 1f ? b[2] : Math.min(b[2], left);
            left -= b[2];
            if (w <= 0f) break;
            float reach = b[3] * 0.08f;                                      // a little above and below the letters
            out.add(new float[]{rtl ? b[0] + b[2] - w : b[0], b[1] - reach, rtl ? b[0] + b[2] : b[0] + w, b[1] + b[3] + reach});
        }
        return out;
    }

    /** The scroll, in px, that puts a sentence about a third of the way down a window {@code viewH} tall. */
    public static float scrollTo(int top, int bottom, float viewH, float pageH) {
        float tall = bottom - top;
        float y = tall > viewH * 0.6f ? top - viewH * 0.1f : top + tall / 2f - viewH * 0.36f;
        return Math.max(0f, Math.min(Math.max(0f, pageH - viewH), y));
    }
}
