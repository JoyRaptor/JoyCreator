package cc.joycreator.film;

import java.util.List;

/** Which picture size a camera films many frames a second in. Plain Java. */
public final class QuickSize {

    private QuickSize() { }

    /**
     * The place in {@code sizes} (each width, height) of the one asked for, else of the one nearest to it in area, the first of
     * equals; with nothing asked for (0) of the largest. -1 when there are none.
     */
    public static int pick(List<int[]> sizes, int width, int height) {
        boolean asked = width > 0 && height > 0;
        long best = Long.MAX_VALUE;
        int at = -1;
        for (int i = 0; i < sizes.size(); i++) {
            int w = sizes.get(i)[0], h = sizes.get(i)[1];
            if (asked && w == width && h == height) return i;
            long area = (long) w * h, off = asked ? Math.abs(area - (long) width * height) : -area;
            if (off < best) {
                best = off;
                at = i;
            }
        }
        return at;
    }
}
