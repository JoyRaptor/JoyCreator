package com.fadcam.gadgets;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Locale;

/**
 * The sound meter gadget (P090): a glowing bar that jumps with the sound and falls back slowly,
 * a peak tick that holds a moment, and the level in dB. Cyan while comfortable, amber when loud,
 * the danger red near the top.
 */
final class SoundMeterGadget {

    private static final float LOUD_DB = 72f, TOO_LOUD_DB = 85f;
    private static final long PEAK_HOLD_MS = 1500;

    private float shown = 0f;
    private float peak = 0f;
    private long peakAtMs;

    void reset() {
        shown = 0f;
        peak = 0f;
        peakAtMs = 0L;
    }

    void draw(Canvas c, RectF s, GadgetPainter p, float shownDb, float dtSeconds, long nowMs,
              String noMic, String dbFmt) {
        float cx = s.centerX();
        float h = s.height();
        float w = Math.min(s.width() * 0.84f, h * 2.8f);
        float by = s.top + h * 0.42f;
        float bh = h * 0.16f;
        RectF track = new RectF(cx - w / 2f, by - bh / 2f, cx + w / 2f, by + bh / 2f);
        p.box(c, track, bh / 2f, p.inkDim, 0.6f, 0.4f);
        if (shownDb < 0f) {
            p.text(c, noMic, cx, s.top + h * 0.8f, h * 0.16f, p.inkDim, 0.8f, Paint.Align.CENTER);
            reset();
            return;
        }
        shown = SoundLevel.ballistic(shown, shownDb, dtSeconds);
        if (shown >= peak || nowMs - peakAtMs > PEAK_HOLD_MS) {
            peak = shown;
            peakAtMs = nowMs;
        }
        int col = shown >= TOO_LOUD_DB ? p.danger : (shown >= LOUD_DB ? p.careful : p.armed);
        float inset = p.u * 1.5f;
        float fillW = (w - 2 * inset) * SoundLevel.barFill(shown);
        if (fillW > bh * 0.3f) {
            RectF f = new RectF(track.left + inset, track.top + inset, track.left + inset + fillW, track.bottom - inset);
            p.bar(c, f, (bh - 2 * inset) / 2f, col, 0.9f);
        }
        float px = track.left + inset + (w - 2 * inset) * SoundLevel.barFill(peak);
        p.line(c, px, track.top - h * 0.03f, px, track.bottom + h * 0.03f, p.ink, 0.7f, 0.7f);
        String label = String.format(Locale.US, dbFmt, Math.round(shown));
        p.text(c, label, cx, s.top + h * 0.8f, h * 0.18f, p.ink, 0.95f, Paint.Align.CENTER);
    }
}
