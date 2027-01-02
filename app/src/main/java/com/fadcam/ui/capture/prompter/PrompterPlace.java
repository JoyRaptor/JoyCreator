package com.fadcam.ui.capture.prompter;

/**
 * DOC-1d: where the column of words sits (pure Java, PC-tested in tools/capture-tests). Owner 12-10: the general area
 * near the camera at the top centre, not an exact punch-hole fit. The column centres under the lens when the phone says
 * where its cutout is (a centred hole: the middle; a Fold's inner screen: off to one side), else in the middle (the
 * Note 9 has no hole; its lens is in the bezel above the middle), and always stays inside the picture.
 */
public final class PrompterPlace {

    private PrompterPlace() {}

    /** The column's width as a share of the room: narrowest, widest, one step, the default. */
    public static final float MIN_WIDTH = 0.4f, MAX_WIDTH = 1f, WIDTH_STEP = 0.1f, DEFAULT_WIDTH = 1f;
    /** How solid the page behind the words is: one step, the default (the face is seen through it). */
    public static final float BACKING_STEP = 0.1f, DEFAULT_BACKING = 0.2f;
    /** From this solid on, a light look has enough paper behind it for its dark words. */
    public static final float PAGE_FROM = 0.6f;
    /** The share of the window's height over which the words fade out at its top and come in at its bottom. */
    public static final float FADE_TOP = 0.14f, FADE_BOTTOM = 0.36f;
    /** The words' size factor: smallest, biggest, one step. */
    public static final float MIN_SIZE = 0.6f, MAX_SIZE = 2.4f, SIZE_STEP = 0.1f;
    /** The reading line, as a share of the window's height from its top. */
    public static final float READING_LINE = 0.3f;

    /**
     * The column's left edge and width in a room {@code roomW} px wide.
     *
     * @param lensX the lens's x in the room's own px (the cutout's middle), or a negative number when unknown
     * @param share the column's width as a share of the room ({@link #MIN_WIDTH} to {@link #MAX_WIDTH})
     * @return {left, width}
     */
    public static float[] column(float roomW, float lensX, float share) {
        if (roomW <= 0f) return new float[]{0f, 0f};
        float w = roomW * clampWidth(share);
        float centre = lensX >= 0f && lensX <= roomW ? lensX : roomW / 2f;
        float left = Math.max(0f, Math.min(roomW - w, centre - w / 2f));
        return new float[]{left, w};
    }

    public static float clampWidth(float share) {
        return Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, share));
    }

    public static float clampSize(float k) {
        return Math.max(MIN_SIZE, Math.min(MAX_SIZE, k));
    }

    /** One step wider (1) or narrower (-1), on the step grid. */
    public static float stepWidth(float share, int dir) {
        return clampWidth(Math.round(share / WIDTH_STEP) * WIDTH_STEP + dir * WIDTH_STEP);
    }

    /** One step more solid (1) or clearer (-1), on the step grid. */
    public static float stepBacking(float k, int dir) {
        return clampBacking(Math.round(k / BACKING_STEP) * BACKING_STEP + dir * BACKING_STEP);
    }

    public static float clampBacking(float k) {
        return Math.max(0f, Math.min(1f, k));
    }

    /** One step bigger (1) or smaller (-1), on the step grid. */
    public static float stepSize(float k, int dir) {
        return clampSize(Math.round(k / SIZE_STEP) * SIZE_STEP + dir * SIZE_STEP);
    }

    /**
     * Owner's addition (DOC-1 B1/B2): the speed strip moves anywhere on the screen, not just the picture. Its top-left
     * {@code (x, y)} kept wholly inside a room {@code roomW} x {@code roomH} and above the {@code bottomInset} px the
     * dock covers, so it can always be reached again. Returns {x, y}.
     */
    public static float[] keepOnScreen(float x, float y, float w, float h, float roomW, float roomH, float bottomInset) {
        float maxX = Math.max(0f, roomW - w), maxY = Math.max(0f, roomH - Math.max(0f, bottomInset) - h);
        return new float[]{Math.max(0f, Math.min(maxX, x)), Math.max(0f, Math.min(maxY, y))};
    }

    /** The farthest the words scroll: the last line can come up to the reading line. */
    public static float maxScroll(float docH, float windowH) {
        return Math.max(0f, docH - windowH * READING_LINE);
    }
}
