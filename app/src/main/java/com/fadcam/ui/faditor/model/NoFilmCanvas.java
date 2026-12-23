package com.fadcam.ui.faditor.model;

/**
 * The canvas of a project with no film: its spine holds only the generated black spacer (the automatic black under a
 * picture layer in a blank audio project, or gap spacers). One answer for the preview and the export.
 *
 * <p>The export already called this 1080x1920 (portrait, the "we have no idea" default in
 * {@code ExportManager.inferSourceDims}); the preview measured the 16x16 spacer itself and drew a square. So such a
 * project previewed square and exported 9:16, and a frame painted in JoyBrush came back narrower than the canvas
 * (DOOR-4 limit, 12-05). Both now ask this class.</p>
 */
public final class NoFilmCanvas {

    private NoFilmCanvas() {}

    /** The generated black spacer's file name: a gap, never content. */
    public static final String SPACER_FILE = "faditor_gap_black.png";

    public static final int WIDTH = 1080;
    public static final int HEIGHT = 1920;

    /** Width over height of a project with no film. */
    public static float aspect() {
        return (float) WIDTH / HEIGHT;
    }

    /**
     * The export canvas for a project whose first shape-bearing clip is a picture of {@code w} x {@code h} (as displayed,
     * EXIF turn applied). The preview takes the picture's shape ({@code FaditorEditorActivity.resolveCanvasAspect}); the
     * export used to letterbox it into 1080x1920 (DOOR-4 DR4-d, 12-09). Same shape as the picture, fitted inside the
     * 1920 x 1080 box in the picture's own orientation, never enlarged, even sides for the encoder. Null for no size.
     */
    public static int[] fitPicture(int w, int h) {
        if (w <= 0 || h <= 0) return null;
        int longEdge = Math.max(w, h), shortEdge = Math.min(w, h);
        double scale = Math.min(1.0, Math.min((double) HEIGHT / longEdge, (double) WIDTH / shortEdge));
        // round DOWN to even: rounding to nearest made an 801-wide picture 802 (enlarged)
        int outW = Math.max(2, (int) Math.floor(w * scale / 2.0 + 1e-9) * 2);
        int outH = Math.max(2, (int) Math.floor(h * scale / 2.0 + 1e-9) * 2);
        return new int[]{outW, outH};
    }

    /**
     * The export canvas for a project whose first shape-bearing clip is a solid colour {@code w} x {@code h}: the same
     * shape, as big as the box allows. The still is only 192 pixels long, and a film with nothing else under it came out
     * 192 x 108 (12-23). Null for no size.
     */
    public static int[] fitSolid(int w, int h) {
        if (w <= 0 || h <= 0) return null;
        double scale = Math.min((double) HEIGHT / Math.max(w, h), (double) WIDTH / Math.min(w, h));
        return new int[]{Math.max(2, (int) Math.floor(w * scale / 2.0 + 1e-9) * 2), Math.max(2, (int) Math.floor(h * scale / 2.0 + 1e-9) * 2)};
    }

    /** True for the generated black spacer's address (any scheme), which never decides a canvas. */
    public static boolean isSpacer(String uri) {
        return uri != null && uri.endsWith(SPACER_FILE);
    }
}
