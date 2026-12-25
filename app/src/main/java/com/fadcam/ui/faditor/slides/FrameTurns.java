package com.fadcam.ui.faditor.slides;

/**
 * Whose turn it is while a card is filmed: the screen's thread draws a frame, another one packs and saves it. The next is
 * drawn only when a sheet is free, so a slow disk never piles up pictures.
 */
public final class FrameTurns {
    private final int frames, sheets;
    private int drawn, saved;

    public FrameTurns(int frames, int sheets) {
        this.frames = frames;
        this.sheets = sheets;
    }

    /** The frame to draw now, or -1: all are drawn, or every sheet is still being saved. */
    public int next() { return drawn < frames && drawn - saved < sheets ? drawn : -1; }

    public void drew() { drawn++; }

    /** @return true if drawing had to wait for this one */
    public boolean savedOne() {
        boolean waited = drawn < frames && drawn - saved >= sheets;
        saved++;
        return waited;
    }

    /** Every frame is on the disk. */
    public boolean done() { return saved >= frames; }

    public int saved() { return saved; }
}
