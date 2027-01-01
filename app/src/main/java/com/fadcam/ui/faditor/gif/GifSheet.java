package com.fadcam.ui.faditor.gif;

import java.util.List;

/**
 * An animated GIF laid out as an ordinary sprite sheet (cloud job 23 gives job 15's engine its door: Studio › Add ›
 * Sprite › pick a GIF). Frames go left to right, top to bottom on a near-square grid; the GIF's delays become the
 * clip's frame holds and frame rate ({@link GifClipTiming}); a looping GIF makes a "loop" clip, any other a "once" clip.
 * Pure Java, so it is tested on the PC (tools/jvm-harness/GifTest).
 */
public final class GifSheet {
    /** Longest side of the packed sheet (the sprite renderer's own decode bound). */
    public static final int MAX_SIDE = 4096;

    public final int cols, rows, cellW, cellH, width, height;
    /** The packed picture, ARGB, row by row ({@code width * height}). */
    public final int[] argb;
    public final float fps;
    public final List<Integer> weights;
    /** "loop" or "once". */
    public final String clipType;

    private GifSheet(int cols, int rows, int cellW, int cellH, int[] argb, float fps, List<Integer> weights, String clipType) {
        this.cols = cols;
        this.rows = rows;
        this.cellW = cellW;
        this.cellH = cellH;
        this.width = cols * cellW;
        this.height = rows * cellH;
        this.argb = argb;
        this.fps = fps;
        this.weights = weights;
        this.clipType = clipType;
    }

    /** The sheet, or null for a still GIF (it stays a picture) or one too big for one sheet (the caller says so). */
    public static GifSheet of(GifData g) {
        if (g == null || !g.isAnimated() || g.width <= 0 || g.height <= 0) return null;
        int n = g.frameCount();
        int[] grid = grid(n, g.width, g.height);
        if (grid == null) return null;
        int cols = grid[0], rows = grid[1];
        int w = cols * g.width, h = rows * g.height;
        int[] out = new int[w * h];
        for (int i = 0; i < n; i++) {
            int[] f = g.frames.get(i);
            int ox = (i % cols) * g.width, oy = (i / cols) * g.height;
            for (int y = 0; y < g.height; y++) System.arraycopy(f, y * g.width, out, (oy + y) * w + ox, g.width);
        }
        return new GifSheet(cols, rows, g.width, g.height, out, GifClipTiming.defaultFps(g.delaysMs),
                GifClipTiming.weights(g.delaysMs), g.loopsForever() ? "loop" : "once");
    }

    /** {columns, rows} for {@code n} pictures of this size, or null when they do not fit on one sheet. */
    public static int[] grid(int n, int width, int height) {
        int cols = (int) Math.ceil(Math.sqrt(n)), rows = (n + cols - 1) / cols;
        if ((long) cols * width > MAX_SIDE || (long) rows * height > MAX_SIDE) {   // a wide or a tall one: the sheet nearest to square that does fit
            int most = MAX_SIDE / width, high = MAX_SIDE / height;
            if ((long) most * high < n) return null;
            cols = Math.max((n + high - 1) / high, Math.min(cols, most));
            rows = (n + cols - 1) / cols;
        }
        return new int[]{cols, rows};
    }

    /** True when the bytes start like a GIF ("GIF87a" / "GIF89a"), whatever the file is called. */
    public static boolean looksLikeGif(byte[] b) {
        return b != null && b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8' && (b[4] == '7' || b[4] == '9') && b[5] == 'a';
    }
}
