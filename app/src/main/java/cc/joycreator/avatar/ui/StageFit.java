package cc.joycreator.avatar.ui;

/**
 * How the character is framed on the plain stage (audit item 6), the pilot's {@code app.fit} and {@code app.fitTo}
 * (tools/avatarlab/al-app.js): the drawing's own box (not its whole canvas), widened while it is alive and walks, fitted into
 * what the hint pill at the top and the buttons and strip at the bottom leave, 14 dp clear of the sides, never more than five
 * times the whole canvas's fit. Pure Java (no Android types) so {@code StageFitTest} can run it on the PC.
 */
public final class StageFit {
    private StageFit() {}

    /** The pilot's numbers: side pad, the least top room (under the hint pill), the smallest picture before both rooms are dropped. */
    public static final float PAD_DP = 14, TOP_MIN_DP = 44, LEAST_DP = 140;

    /**
     * The box to fit, character pixels {x0, y0, x1, y1}. {@code rest}: the drawing's box at rest (null: the whole canvas).
     * {@code walks}: alive and it travels, so room to walk either side (0.7 of its width), a little above (0.1) and below (0.05;
     * more while it walks toward you: {@code below}, {@code side} from the depth walk, character pixels).
     */
    public static float[] box(double[] rest, float w, float h, boolean walks, float below, float side) {
        float x0 = 0, y0 = 0, x1 = w, y1 = h;
        if (rest != null && rest.length >= 4 && rest[2] - rest[0] > 1 && rest[3] - rest[1] > 1) {
            x0 = (float) rest[0];
            y0 = (float) rest[1];
            x1 = (float) rest[2];
            y1 = (float) rest[3];
        }
        if (walks) {
            float bw = x1 - x0, bh = y1 - y0, sx = Math.max(bw * 0.7f, side), by = Math.max(bh * 0.05f, below);
            return new float[]{x0 - sx, y0 - bh * 0.1f, x1 + sx, y1 + by};
        }
        if (side > 0 || below > 0) return new float[]{x0 - side, y0, x1 + side, y1 + below};
        return new float[]{x0, y0, x1, y1};
    }

    /**
     * Scale and origin {s, ox, oy} (character pixels to stage pixels) that fit {@code b} into a {@code width} x {@code height} stage.
     * {@code top}: pixels the hint pill takes (the least is 44 dp); {@code bottom}: pixels the buttons and strip take.
     */
    public static float[] fit(float[] b, float width, float height, float top, float bottom, float dp, float canvasW, float canvasH) {
        return fit(b, width, height, top, bottom, dp, canvasW, canvasH, PAD_DP);
    }

    /** As above with the side pad in dp (the pilot closes in on a part with 8, frames the whole character with 14). */
    public static float[] fit(float[] b, float width, float height, float top, float bottom, float dp, float canvasW, float canvasH, float padDp) {
        float w = Math.max(8, b[2] - b[0]), hh = Math.max(8, b[3] - b[1]);
        float t = Math.max(TOP_MIN_DP * dp, top), bot = Math.max(0, bottom);
        if (height - t - bot < LEAST_DP * dp) {
            t = TOP_MIN_DP * dp;
            bot = 0;
        }
        float pad = padDp * dp;
        float s = Math.min((width - pad * 2) / w, (height - t - bot - pad * 1.4f) / hh);
        float full = canvasW > 0 && canvasH > 0 ? Math.min(width / canvasW, height / canvasH) : s;
        s = Math.max(1e-4f, Math.min(s, full * 5));
        return new float[]{s, (width - w * s) / 2f - b[0] * s, t + (height - t - bot - hh * s) / 2f - b[1] * s};
    }
}
