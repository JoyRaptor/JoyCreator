package com.fadcam.ui.faditor.audio.fx;

/**
 * The wire between an open EQ card and the sound now playing through it: the spectrum's samples one way, the momentary
 * listening aids (compare, hear one band) the other. Never saved and never part of the edit. Everything here is only
 * honoured while the card keeps calling {@link #beat}, so a closed drawer or an export can never be left altered.
 */
public final class EqLive {
    public static final int SIZE = 8192;
    private static final long BEAT_NS = 600_000_000L;

    private volatile long beat;
    /** Play the sound without the EQ, at the EQ's own loudness. */
    public volatile boolean before;
    /** Hear only this band's part of the sound; -1 = all of it. */
    public volatile int solo = -1;
    /** The point last touched, kept while the card is redrawn. */
    public int selected = 0;

    final float[] in = new float[SIZE], out = new float[SIZE];
    volatile int at;
    volatile int rate = 48000;
    /** When sound last went through, so a paused graph can let its spectrum fall. */
    volatile long fed;

    /** The card is on screen: call every frame. */
    public void beat() { beat = System.nanoTime(); }

    boolean watched() { return beat != 0 && System.nanoTime() - beat < BEAT_NS; }

    void feed(float dry, float wet) {
        int i = at;
        in[i] = dry;
        out[i] = wet;
        at = (i + 1) & (SIZE - 1);
    }

    public int rate() { return rate; }

    /** Sound went through in the last moment. */
    public boolean flowing() { return fed != 0 && System.nanoTime() - fed < 250_000_000L; }

    /** The newest {@code n} samples, oldest first. */
    public void latest(boolean wet, float[] into) {
        float[] src = wet ? out : in;
        int n = into.length, i = (at - n) & (SIZE - 1);
        for (int k = 0; k < n; k++) into[k] = src[(i + k) & (SIZE - 1)];
    }
}
