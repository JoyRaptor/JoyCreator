package com.fadcam.ui.faditor.timeline;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;

import java.util.Locale;

/** The times along the top of the timeline: as many as there is room for, with finer ticks between them. */
final class TimeRuler {

    private static final long[] STEPS = {100, 200, 500, 1_000, 2_000, 5_000, 10_000, 30_000, 60_000, 120_000, 300_000};

    private final float dp;
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), word = new Paint(Paint.ANTI_ALIAS_FLAG);

    TimeRuler(float density) {
        dp = density;
        tick.setColor(Studio.OFF);
        word.setColor(Studio.INK_FAINT);
        word.setTextSize(9 * dp);
        word.setTypeface(Typeface.MONOSPACE);
        word.setTextAlign(Paint.Align.RIGHT);   // a time stands before its tick
    }

    /**
     * @param zero where 0 s is, {@code second} how wide one is, {@code foot} where the ticks stand, in pixels
     * @param from the first moment to be seen; only what is seen is drawn, however long the film
     * @param to   the last one, no later than {@code end}, where the film stops
     */
    void draw(@NonNull Canvas canvas, float zero, float second, float foot, long from, long to, long end) {
        long times = step(second), middle = times, fine = times;
        if (times >= 60_000) {
            middle = 30_000;
            fine = 10_000;
        } else if (times >= 30_000) {
            middle = 10_000;
            fine = 5_000;
        } else if (times >= 1_000) {
            if (times >= 5_000) middle = 1_000;
            fine = 200;
        }
        if (second > 25 * dp) ticks(canvas, zero, second, foot, from, to, end, fine, middle, 1.5f, 1f);
        if (middle < times) ticks(canvas, zero, second, foot, from, to, end, middle, times, 3f, 1.5f);
        ticks(canvas, zero, second, foot, from, to, end, times, 0, 5f, 2f);
    }

    /** One every {@code step}, but where {@code above} has its own; with nothing above them they carry the times. */
    private void ticks(Canvas canvas, float zero, float second, float foot, long from, long to, long end, long step, long above, float high, float thick) {
        tick.setStrokeWidth(thick * dp);
        for (long t = Math.max(0, (from / step - 1) * step); t <= Math.min(end, to + step); t += step) {
            if (above > 0 && t % above == 0) continue;
            float x = zero + t / 1000f * second;
            canvas.drawLine(x, foot - high * dp, x, foot, tick);
            if (above == 0) canvas.drawText(at(t), x, foot - (high + 2) * dp, word);
        }
    }

    /** The finest at which two times keep 60 dp between them. */
    private long step(float second) {
        for (long s : STEPS) if (s / 1000f * second >= 60 * dp) return s;
        return STEPS[STEPS.length - 1];
    }

    /** A moment on it: "0s", "0.5s", "12s", "1:05", "1:05.2". */
    @NonNull
    static String at(long ms) { return ms < 60_000 ? length(ms) : length(ms) + (ms % 1000 >= 100 ? "." + ms % 1000 / 100 : ""); }

    /** How long a clip is, for on the clip: tenths only under a minute. */
    @NonNull
    static String length(long ms) {
        long s = Math.max(0, ms) / 1000, tenth = Math.max(0, ms) % 1000 / 100;
        if (s >= 60) return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
        return tenth > 0 ? s + "." + tenth + "s" : s + "s";
    }
}
