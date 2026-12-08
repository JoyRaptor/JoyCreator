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

    /** True for the generated black spacer's address (any scheme), which never decides a canvas. */
    public static boolean isSpacer(String uri) {
        return uri != null && uri.endsWith(SPACER_FILE);
    }
}
