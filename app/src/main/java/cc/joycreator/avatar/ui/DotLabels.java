package cc.joycreator.avatar.ui;

/**
 * Where the pins' names go on the picture, so no two run together (PARITY row 26: the head in hand showed four "Neck" pins, one
 * per drawing it shows, and their words were printed over each other). As the pilot ({@code al-app.js}, the pin's name on a dark
 * pill to its right): each name goes to the right of its dot, or else to the left, above or below, at the first place that
 * covers no name already placed and no other dot. A name the same as one already placed close by is not written again (one
 * label per spot: the pilot's head shows one Neck). Pure (no Android), so a JVM check can hold it to that.
 */
public final class DotLabels {

    private DotLabels() {
    }

    /**
     * The pill of each name, {left, top, right, bottom}, or null where the name is not written.
     *
     * @param x, y    the dots
     * @param names   each dot's name (null: none)
     * @param widths  each name's width as drawn
     * @param h       a pill's height
     * @param r       a dot's radius
     * @param pad     the pill's padding either side of the words
     * @param near    how close a same-named dot must be for its name to be left out
     */
    public static float[][] place(float[] x, float[] y, String[] names, float[] widths, float h, float r, float pad, float near) {
        int n = x.length;
        float[][] out = new float[n][];
        for (int i = 0; i < n; i++) {
            if (names[i] == null) continue;
            boolean said = false;
            for (int j = 0; j < i && !said; j++)
                if (out[j] != null && names[i].equals(names[j]) && Math.hypot(x[i] - x[j], y[i] - y[j]) < near) said = true;
            if (said) continue;
            float w = widths[i] + 2 * pad;
            float[] chosen = null;
            for (int ring = 1; ring <= 4 && chosen == null; ring++) {      // close by first, then a step further out each time
                float gap = r * 1.3f + (ring - 1) * h;
                float[][] tries = {
                        {x[i] + gap, y[i] - h / 2},                // right (the pilot's place)
                        {x[i] - gap - w, y[i] - h / 2},            // left
                        {x[i] - w / 2, y[i] - gap - h},            // above
                        {x[i] - w / 2, y[i] + gap},                // below
                        {x[i] + gap, y[i] - gap - h},              // up right
                        {x[i] + gap, y[i] + gap},                  // down right
                        {x[i] - gap - w, y[i] - gap - h},          // up left
                        {x[i] - gap - w, y[i] + gap}};             // down left
                for (float[] t : tries) {
                    float[] box = {t[0], t[1], t[0] + w, t[1] + h};
                    if (free(box, out, x, y, i, r)) {
                        chosen = box;
                        break;
                    }
                }
            }
            if (chosen == null) chosen = new float[]{x[i] + r * 1.3f, y[i] - h / 2, x[i] + r * 1.3f + w, y[i] + h / 2};   // (a crowd: the pilot's place)
            out[i] = chosen;
        }
        return out;
    }

    private static boolean free(float[] box, float[][] placed, float[] x, float[] y, int self, float r) {
        for (float[] o : placed) if (o != null && overlap(box, o)) return false;
        for (int k = 0; k < x.length; k++)
            if (k != self && x[k] + r > box[0] && x[k] - r < box[2] && y[k] + r > box[1] && y[k] - r < box[3]) return false;
        return true;
    }

    /** Two pills overlap (touching edges do not). */
    public static boolean overlap(float[] a, float[] b) {
        return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
    }
}
