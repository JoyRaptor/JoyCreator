package com.fadcam.gadgets;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Locale;

/**
 * The level gadget (P090, the old "Clinometer"): a bubble in a faint tube that leans with the
 * picture, its lean in degrees under it and the forward tilt beside. The bubble is cyan while
 * leaning and turns the studio's "go" green once the horizon is straight. Lying flat it becomes a
 * surface level (left-right slope).
 */
final class LevelGadget {

    /** Degrees from centre to either end of the tube. */
    private static final float RANGE = 10f;
    private static final float SMOOTH = 0.3f;

    private float shownLean = Float.NaN;

    void reset() {
        shownLean = Float.NaN;
    }

    void draw(Canvas c, RectF s, GadgetPainter p, float gx, float gy, float gz, boolean hasData,
              boolean hasSensor, String noSensor, String flatWord, String tiltFmt) {
        float cx = s.centerX();
        float h = s.height();
        if (!hasSensor || !hasData) {
            p.text(c, hasSensor ? "…" : noSensor, cx, s.top + h * 0.62f, h * 0.2f, p.inkDim, 0.8f, Paint.Align.CENTER);
            return;
        }
        boolean flat = LevelMath.flat(gx, gy, gz);
        float lean = flat ? LevelMath.flatSlopeX(gx, gz) : LevelMath.roll(gx, gy);
        shownLean = Float.isNaN(shownLean) ? lean : shownLean + (lean - shownLean) * SMOOTH;

        float tubeW = Math.min(s.width() * 0.8f, h * 2.6f);
        float tubeH = h * 0.2f;
        float ty = s.top + h * 0.42f;
        RectF tube = new RectF(cx - tubeW / 2f, ty - tubeH / 2f, cx + tubeW / 2f, ty + tubeH / 2f);
        p.box(c, tube, tubeH / 2f, p.inkDim, 0.6f, 0.45f);
        float r = tubeH * 0.34f;
        // Centre marks: the bubble sits between them when level.
        float gap = r * 1.35f;
        p.line(c, cx - gap, tube.top - h * 0.03f, cx - gap, tube.bottom + h * 0.03f, p.inkDim, 0.6f, 0.6f);
        p.line(c, cx + gap, tube.top - h * 0.03f, cx + gap, tube.bottom + h * 0.03f, p.inkDim, 0.6f, 0.6f);
        float bx = cx + LevelMath.bubble(shownLean, RANGE) * (tubeW / 2f - r - p.u * 2f);
        boolean level = LevelMath.level(shownLean);
        p.dot(c, bx, ty, r, level ? p.go : p.armed, 1f);

        String lean1 = String.format(Locale.US, "%.1f°", Math.abs(shownLean));
        p.text(c, lean1, cx, s.top + h * 0.8f, h * 0.18f, level ? p.go : p.ink, 0.95f, Paint.Align.CENTER);
        String side = flat ? flatWord
                : String.format(Locale.US, tiltFmt, Math.round(LevelMath.pitch(gx, gy, gz)));
        p.text(c, side, cx, s.top + h * 0.97f, h * 0.12f, p.inkDim, 0.75f, Paint.Align.CENTER);
    }
}
