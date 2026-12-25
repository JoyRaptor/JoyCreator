package com.fadcam.opengl;

/** Where a film's picture goes on a page of another shape: {x, y, width, height}. Plain Java. */
final class PageFit {
    private PageFit() {}

    /** Shapes a hair apart count as the same. @param shape the film's width over its height */
    static boolean same(float shape, int w, int h) {
        return Math.abs(w / (float) h - shape) < 0.01f;
    }

    /** All of the film, in the middle of the page. */
    static int[] whole(float shape, int w, int h) {
        return middle(Math.min(w, Math.round(h * shape)), Math.min(h, Math.round(w / shape)), w, h);
    }

    /** The whole page covered, the film's edges hanging over. */
    static int[] cover(float shape, int w, int h) {
        return middle(Math.max(w, Math.round(h * shape)), Math.max(h, Math.round(w / shape)), w, h);
    }

    static int[] middle(int tw, int th, int w, int h) {
        return new int[]{(w - tw) / 2, (h - th) / 2, tw, th};
    }
}
