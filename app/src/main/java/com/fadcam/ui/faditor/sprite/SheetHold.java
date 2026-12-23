package com.fadcam.ui.faditor.sprite;

/**
 * Keeps the Sprite Lab's sheet findable: however it is dragged or pinched, a part you can grab stays on
 * screen. Android-free (tools/jvm-harness/run-sheethold.sh).
 */
final class SheetHold {
    private SheetHold() {}

    /** Pinching goes from a quarter of the fitted size to forty times it. */
    static final float MIN_ZOOM = 0.25f, MAX_ZOOM = 40f;

    /** How far to move one axis so at least {@code keep} px of {@code a..b} (all of it, when smaller) shows in 0..size. */
    static float shift(float a, float b, float size, float keep) {
        float need = Math.min(Math.min(keep, b - a), size);
        if (b < need) return need - b;
        if (a > size - need) return size - need - a;
        return 0f;
    }

    /** The scale step to use so {@code now * step} stays within the limits around {@code fitted}. */
    static float step(float now, float step, float fitted) {
        if (!(now > 0f) || !(fitted > 0f)) return step;
        float to = Math.max(fitted * MIN_ZOOM, Math.min(fitted * MAX_ZOOM, now * step));
        return to / now;
    }
}
