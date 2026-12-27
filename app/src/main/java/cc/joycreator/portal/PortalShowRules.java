package cc.joycreator.portal;

/** Sums for showing this phone's screen elsewhere. No Android here. */
final class PortalShowRules {

    /** Longer than this helps nobody and tires the phone. */
    private static final int LONGEST = 2560;

    private PortalShowRules() { }

    /** The long side of the picture, from the width that was asked for the screen as it was held then. */
    static int longSide(int screenW, int screenH, int maxWidth) {
        int w = Math.max(64, Math.min(maxWidth, screenW));
        long side = screenH > screenW ? (long) w * screenH / screenW : w;
        return (int) Math.max(320, Math.min(LONGEST, Math.min(side, Math.max(screenW, screenH))));
    }

    /** Width and height of the picture: the screen's shape, in steps the encoder takes. */
    static int[] fit(int screenW, int screenH, int longSide, int stepW, int stepH) {
        int most = Math.max(screenW, screenH);
        return new int[] {step((long) screenW * longSide / most, stepW), step((long) screenH * longSide / most, stepH)};
    }

    private static int step(long v, int by) {
        int s = Math.max(2, by);
        return (int) Math.max(s, (v + s / 2) / s * s);
    }

    /** What is in a field after typing over its selection, and where the cursor goes. A lost cursor means the end. */
    static String typed(String was, int start, int end, String more, int[] cursor) {
        int n = was.length();
        int a = start < 0 || start > n ? n : start, b = end < 0 || end > n ? n : end;
        if (a > b) {
            int c = a;
            a = b;
            b = c;
        }
        cursor[0] = a + more.length();
        return was.substring(0, a) + more + was.substring(b);
    }

    /** One step of the Backspace key; {@code forward} for Delete. Whole emoji go at once. */
    static String erased(String was, int start, int end, boolean forward, int[] cursor) {
        int n = was.length();
        int a = start < 0 || start > n ? n : start, b = end < 0 || end > n ? n : end;
        if (a > b) {
            int c = a;
            a = b;
            b = c;
        }
        if (a == b) {
            if (forward) b = b < n ? was.offsetByCodePoints(b, 1) : b;
            else a = a > 0 ? was.offsetByCodePoints(a, -1) : a;
        }
        cursor[0] = a;
        return was.substring(0, a) + was.substring(b);
    }

    /** A wheel's turn as a finger's way: where it starts and ends on a side this long. A start that leaves no room moves. */
    static float[] swipe(float at, float by, float side) {
        float edge = side * .08f, low = edge, high = side - edge;
        float way = Math.max(low - high, Math.min(high - low, by));
        float from = Math.max(low, Math.min(high, at));
        if (from + way > high) from = high - way;
        if (from + way < low) from = low - way;
        return new float[] {from, from + way};
    }
}
