package cc.joycreator.avatar.file;

/**
 * The little picture on a stance's button (PARITY row 25): a stick figure in the pose, drawn in a 0..1 box. Pure numbers so the
 * pictures are tested on the PC and the phone only strokes them.
 */
public final class StanceIcon {
    private StanceIcon() {}

    /** Strokes as {x1, y1, x2, y2}, y down. */
    public static float[][] segments(String kind) {
        switch (kind == null ? "other" : kind) {
            case "stand":
                return new float[][]{{.5f, .30f, .5f, .60f}, {.5f, .38f, .30f, .52f}, {.5f, .38f, .70f, .52f}, {.5f, .60f, .36f, .92f}, {.5f, .60f, .64f, .92f}};
            case "sit":
                return new float[][]{{.40f, .28f, .40f, .62f}, {.40f, .62f, .72f, .62f}, {.72f, .62f, .72f, .92f}, {.40f, .38f, .62f, .50f}, {.30f, .92f, .90f, .92f}};
            case "crouch":
                return new float[][]{{.45f, .42f, .45f, .64f}, {.45f, .64f, .70f, .70f}, {.70f, .70f, .52f, .92f}, {.45f, .50f, .68f, .58f}, {.30f, .92f, .80f, .92f}};
            case "lie":
                return new float[][]{{.30f, .70f, .72f, .70f}, {.45f, .70f, .52f, .52f}, {.72f, .70f, .92f, .62f}, {.72f, .70f, .92f, .78f}, {.10f, .88f, .95f, .88f}};
            case "fours":
                return new float[][]{{.30f, .44f, .72f, .50f}, {.30f, .44f, .26f, .90f}, {.42f, .46f, .42f, .90f}, {.66f, .50f, .62f, .90f}, {.76f, .50f, .80f, .90f}};
            default:
                return new float[][]{{.5f, .30f, .5f, .60f}, {.5f, .40f, .32f, .30f}, {.5f, .40f, .68f, .30f}, {.5f, .60f, .38f, .90f}, {.5f, .60f, .62f, .90f}};
        }
    }

    /** The head: {cx, cy, radius}. */
    public static float[] head(String kind) {
        switch (kind == null ? "other" : kind) {
            case "sit":
                return new float[]{.40f, .18f, .09f};
            case "crouch":
                return new float[]{.45f, .32f, .09f};
            case "lie":
                return new float[]{.24f, .66f, .09f};
            case "fours":
                return new float[]{.20f, .38f, .09f};
            default:
                return new float[]{.5f, .18f, .09f};
        }
    }
}
