package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import com.fadcam.ui.faditor.Studio;

/**
 * The default look: cyan bars of the voice's recent loudness, newest on the right, mirrored
 * about the middle. Cheap: one peak per sound block, plain rectangles, no allocation per frame.
 */
final class VoiceBarsLook extends View implements VoiceLookSurface {
    private static final int BARS = 48;
    /** No sound for this long (paused, stopped): the bars fall flat. */
    private static final long QUIET_MS = 200;

    private final float[] peaks = new float[BARS];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int head;
    private volatile long lastPcm;
    private long lastFrame;
    private boolean running;

    VoiceBarsLook(Context c) {
        super(c);
        paint.setColor(Studio.ARMED);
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
        synchronized (peaks) {
            head = (head + 1) % BARS;
            peaks[head] = level;
        }
        lastPcm = SystemClock.uptimeMillis();
    }

    @Override
    public void setRunning(boolean on) {
        running = on;
        if (on) postInvalidateOnAnimation();
    }

    @Override public void release() { running = false; }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean quiet = now - lastPcm > QUIET_MS;
        float w = getWidth(), h = getHeight();
        float slot = w / BARS, bar = Math.max(2f, slot * 0.45f), mid = h * 0.5f;
        synchronized (peaks) {
            if (quiet && now - lastFrame > 30) {
                for (int i = 0; i < BARS; i++) peaks[i] *= 0.85f;   // fall flat gently
                lastFrame = now;                                     // one fall step per 30 ms, whatever the frame rate
            }
            for (int i = 0; i < BARS; i++) {
                float p = peaks[(head + 1 + i) % BARS];
                float half = Math.max(bar * 0.5f, p * h * 0.45f);
                float x = i * slot + (slot - bar) * 0.5f;
                paint.setAlpha(90 + Math.round(165f * i / (BARS - 1)));   // older bars fade
                c.drawRoundRect(x, mid - half, x + bar, mid + half, bar * 0.5f, bar * 0.5f, paint);
            }
        }
        if (!quiet) lastFrame = now;
        boolean flat = true;
        synchronized (peaks) { for (float p : peaks) if (p > 0.01f) { flat = false; break; } }
        if (running || !flat) postInvalidateOnAnimation();   // after a take: keep falling until flat, then rest
    }
}
