package com.fadcam.gadgets;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Locale;

/**
 * The compass gadget (P090): a heading tape across its slot, like a camera or drone HUD. The
 * cyan index marks where the camera looks; ticks and letters fade out toward the ends; north
 * carries the magenta "live" colour so it is found at a glance.
 */
final class CompassGadget {

    /** Degrees shown each side of the index. */
    private static final float SPAN = 60f;
    private static final float SMOOTH = 0.25f;

    private float shown = -1f;

    void reset() {
        shown = -1f;
    }

    void draw(Canvas c, RectF s, GadgetPainter p, float headingRaw, boolean hasSensor, String noSensor) {
        float cx = s.centerX();
        float h = s.height();
        if (!hasSensor || headingRaw < 0f) {
            p.text(c, hasSensor ? "…" : noSensor, cx, s.top + h * 0.62f, h * 0.2f, p.inkDim, 0.8f, Paint.Align.CENTER);
            return;
        }
        shown = HeadingMath.smooth(shown, headingRaw, SMOOTH);
        float tapeY = s.top + h * 0.56f;
        float half = s.width() * 0.46f;
        float pxPerDeg = half / SPAN;
        int first = (int) Math.floor((shown - SPAN) / 5f) * 5;
        for (int d = first; d <= shown + SPAN + 5; d += 5) {
            float off = HeadingMath.shortest(shown, d);
            if (Math.abs(off) > SPAN) continue;
            float x = cx + off * pxPerDeg;
            float t = Math.abs(off) / SPAN;
            float a = 1f - t * t;
            int deg = (int) HeadingMath.wrap360(d);
            boolean major = deg % 15 == 0;
            float len = major ? h * 0.13f : h * 0.07f;
            p.line(c, x, tapeY, x, tapeY - len, p.inkDim, major ? 0.9f : 0.6f, a * 0.8f);
            if (deg % 45 == 0) {
                String name = HeadingMath.cardinal(deg);
                boolean main = name.length() == 1;
                int col = deg == 0 ? p.live : (main ? p.ink : p.inkDim);
                p.text(c, name, x, tapeY - h * 0.2f, h * (main ? 0.17f : 0.12f), col, a, Paint.Align.CENTER);
            }
        }
        // Baseline, fading at both ends.
        p.line(c, cx - half, tapeY, cx - half * 0.35f, tapeY, p.inkDim, 0.5f, 0.25f);
        p.line(c, cx - half * 0.35f, tapeY, cx + half * 0.35f, tapeY, p.inkDim, 0.5f, 0.55f);
        p.line(c, cx + half * 0.35f, tapeY, cx + half, tapeY, p.inkDim, 0.5f, 0.25f);
        // The index: where the camera looks.
        p.index(c, cx, tapeY + h * 0.02f, h * 0.06f, p.armed, 1f);
        int deg = Math.round(shown) % 360;
        String label = String.format(Locale.US, "%d° %s", deg, HeadingMath.cardinal(shown));
        p.text(c, label, cx, tapeY + h * 0.28f, h * 0.18f, p.ink, 0.95f, Paint.Align.CENTER);
    }
}
