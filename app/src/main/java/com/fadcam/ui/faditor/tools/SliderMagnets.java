package com.fadcam.ui.faditor.tools;

import androidx.annotation.NonNull;

/**
 * W1-P008 (one slider style everywhere): the soft magnet on a Studio slider, VisLab's SnapSlider made general
 * (that one is tied to VisLab's knobs). It sticks the value to a handful of places worth landing on exactly
 * (zero, the angle marks, where the slider stood when the finger came down) and lets go a little further out,
 * so a shaky finger at the edge neither jumps nor buzzes. Every value in between stays reachable.
 * Positions are shares of the track, 0..1. Pure, so the phone-free harness checks it (SliderMagnetsTest).
 */
public final class SliderMagnets {

    /** The finger is pulled in when it comes this close to a magnet (a share of the track)... */
    static final float ENTER = 0.025f;
    /** ...and let go a little further out. */
    static final float LEAVE = 0.032f;
    /** Two magnets closer than this are one (the earlier wins). */
    static final float APART = 0.005f;

    private final float[] at;
    private int n;
    private int held = -1;
    private boolean entered;

    /** @param maxMagnets room for this many magnets */
    public SliderMagnets(int maxMagnets) {
        at = new float[Math.max(0, maxMagnets)];
    }

    /**
     * The magnets for a slider from {@code min} to {@code max}: zero, every {@code angleStep} (0 for none) and
     * {@code start}, in that priority. Values off the track are left out.
     */
    @NonNull
    public static SliderMagnets forRange(float min, float max, float angleStep, float start) {
        int marks = angleStep > 0f && max > min ? (int) Math.min(64, Math.floor((max - min) / angleStep) + 2) : 0;
        SliderMagnets m = new SliderMagnets(marks + 2);
        m.addValue(min, max, 0f);
        if (marks > 0) {
            for (float v = (float) (Math.ceil(min / angleStep) * angleStep); v <= max + 1e-4f; v += angleStep) {
                m.addValue(min, max, v);
            }
        }
        m.addValue(min, max, start);
        return m;
    }

    /** Add the magnet for {@code value} on a {@code min}..{@code max} track. */
    public void addValue(float min, float max, float value) {
        if (!(max > min)) return;
        add((value - min) / (max - min));
    }

    /** Add a magnet at track position {@code p} (0..1); ignored off the track, full, or on top of another. */
    public void add(float p) {
        if (Float.isNaN(p) || p < -1e-4f || p > 1f + 1e-4f || n >= at.length) return;
        p = Math.max(0f, Math.min(1f, p));
        for (int i = 0; i < n; i++) if (Math.abs(at[i] - p) < APART) return;
        at[n++] = p;
    }

    public int count() { return n; }

    /**
     * The finger is at {@code pos}. Returns the magnet holding it, or -1 when it is free. A magnet already
     * holding keeps its grip a bit longer.
     */
    public int pull(float pos) {
        int hit = -1;
        float near = ENTER;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(at[i] - pos);
            if (d <= near) { near = d; hit = i; }
        }
        if (hit < 0 && held >= 0 && Math.abs(at[held] - pos) <= LEAVE) hit = held;
        entered = hit >= 0 && hit != held;
        held = hit;
        return hit;
    }

    /** True when the last {@link #pull} just caught a magnet it was not already on (one haptic tick). */
    public boolean entered() { return entered; }

    /** The track position of magnet {@code i}. */
    public float pos(int i) { return at[i]; }

    /** A new drag: nothing held. */
    public void release() { held = -1; entered = false; }
}
