package com.fadcam.gadgets;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Locale;

/**
 * The metal finder gadget (P090, the old "Metal Detector"): the magnetometer's field strength as a
 * glowing bar, a faint violet tick at the resting field it has learned, and the reading in uT. The
 * bar turns amber when the field stands well above rest (iron or a magnet close by).
 */
final class MetalGadget {

    private float rest = -1f;
    private float shown = -1f;

    void reset() {
        rest = -1f;
        shown = -1f;
    }

    void draw(Canvas c, RectF s, GadgetPainter p, float ut, boolean hasSensor, String noSensor, String utFmt) {
        float cx = s.centerX();
        float h = s.height();
        if (!hasSensor || ut < 0f) {
            p.text(c, hasSensor ? "…" : noSensor, cx, s.top + h * 0.62f, h * 0.2f, p.inkDim, 0.8f, Paint.Align.CENTER);
            return;
        }
        shown = shown < 0f ? ut : shown + (ut - shown) * 0.35f;
        rest = FieldMath.rest(rest, shown);
        float w = Math.min(s.width() * 0.84f, h * 2.8f);
        float by = s.top + h * 0.42f;
        float bh = h * 0.16f;
        RectF track = new RectF(cx - w / 2f, by - bh / 2f, cx + w / 2f, by + bh / 2f);
        p.box(c, track, bh / 2f, p.inkDim, 0.6f, 0.4f);
        float inset = p.u * 1.5f;
        float inner = w - 2 * inset;
        float fillW = inner * FieldMath.barFill(shown);
        int col = FieldMath.alert(shown, rest) ? p.careful : p.armed;
        if (fillW > bh * 0.3f) {
            RectF f = new RectF(track.left + inset, track.top + inset, track.left + inset + fillW, track.bottom - inset);
            p.bar(c, f, (bh - 2 * inset) / 2f, col, 0.9f);
        }
        float rx = track.left + inset + inner * FieldMath.barFill(rest);
        p.line(c, rx, track.top - h * 0.04f, rx, track.bottom + h * 0.04f, p.guide, 0.7f, 0.8f);
        String label = String.format(Locale.US, utFmt, Math.round(shown));
        p.text(c, label, cx, s.top + h * 0.8f, h * 0.18f, p.ink, 0.95f, Paint.Align.CENTER);
    }
}
