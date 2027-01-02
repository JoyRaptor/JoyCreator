package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;


/**
 * The default look: the sound lying on the tape ({@link VoiceReelView}). The newest bar stands at the head and they run
 * off to the right as the tape does, little glass bars in the reels' colours. Paused, the tape stands still and so do
 * they. Cheap: one peak per bar, no allocation per frame.
 */
final class VoiceBarsLook extends View implements VoiceLookSurface {
    private static final int BARS = 18;
    /** One bar holds this much sound; it takes as long to move on by one place. */
    private static final long BAR_MS = 90;
    private static final float STEP = 8.8f;

    private final float[] peaks = new float[BARS];
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private VoiceDeck deck = VoiceDeck.of(0, 0);
    private int head;
    private volatile float coming;
    private long lastBar;
    private float moved;
    private boolean running;

    VoiceBarsLook(Context c) {
        super(c);
        edge.setStyle(Paint.Style.STROKE);
    }

    @Override public View view() { return this; }

    @Override
    public void onPcm(short[] samples, int count, int rate) {
        int peak = 0;
        for (int i = 0; i < count; i++) {
            int v = Math.abs((int) samples[i]);
            if (v > peak) peak = v;
        }
        float level = (float) Math.sqrt(peak / 32768f);   // quiet voices still show
        if (level > coming) coming = level;
    }

    @Override
    public void setRunning(boolean on) {
        running = on;
        lastBar = SystemClock.uptimeMillis() - Math.round(moved * BAR_MS);   // it goes on from where it stood
        postInvalidateOnAnimation();
    }

    @Override public void release() { running = false; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        deck = VoiceDeck.of(w, h);
        body.setShader(VoiceReelView.colours(w, h));
        edge.setShader(body.getShader());
    }

    @Override
    protected void onDraw(Canvas c) {
        VoiceDeck d = deck;
        if (d.u <= 0) return;
        if (running) {
            long now = SystemClock.uptimeMillis(), gone = now - lastBar;
            if (gone > 4 * BAR_MS) { lastBar = now - BAR_MS; gone = BAR_MS; }      // the phone was busy: no leap
            while (gone >= BAR_MS) {
                head = (head + 1) % BARS;
                peaks[head] = coming;
                coming = 0f;
                lastBar += BAR_MS;
                gone -= BAR_MS;
            }
            moved = gone / (float) BAR_MS;
        }
        float u = d.u, half = 2.7f * u, least = 2.7f * u, from = d.headX + 15f * u, end = d.rollR - 12f * u;
        edge.setStrokeWidth(1.2f * u);
        for (int i = 0; i < BARS; i++) {
            float x = from + (i + moved) * STEP * u;
            float out = Math.min(1f, (end - x) / (STEP * u));                       // the last one fades at the roller
            if (out <= 0f) break;
            float in = i == 0 ? moved : 1f;                                           // the first one comes out of the head
            float age = (i + moved) / BARS;
            float h = Math.max(least, peaks[(head - i + BARS) % BARS] * d.bar * (1f - 0.35f * age) * (0.3f + 0.7f * in));
            body.setAlpha(Math.round(255 * out * in * Math.max(0.28f, 0.85f - 0.75f * age)));
            edge.setAlpha(Math.round(255 * out * in * (running ? 1f : 0.7f)));
            c.drawRoundRect(x - half, d.tapeY - h, x + half, d.tapeY + h, half, half, body);
            c.drawRoundRect(x - half, d.tapeY - h, x + half, d.tapeY + h, half, half, edge);
        }
        if (running) postInvalidateOnAnimation();
    }
}
