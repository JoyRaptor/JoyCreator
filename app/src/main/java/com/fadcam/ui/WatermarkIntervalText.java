package com.fadcam.ui;

import android.content.Context;
import android.content.res.Resources;

import androidx.annotation.NonNull;

import com.fadcam.R;

import java.text.NumberFormat;

/**
 * The watermark's location update interval in the user's language (UI1-f, 12-09): "5 Sekunden",
 * "1 minute", "1 hour". It used to be English everywhere ("5.0 seconds").
 */
public final class WatermarkIntervalText {

    private WatermarkIntervalText() {}

    @NonNull
    public static String of(@NonNull Context context, long ms) {
        Resources r = context.getResources();
        if (ms >= 3_600_000L && ms % 3_600_000L == 0) {
            int h = (int) (ms / 3_600_000L);
            return r.getQuantityString(R.plurals.watermark_interval_hours, h, number(h));
        }
        if (ms >= 60_000L && ms % 60_000L == 0) {
            int m = (int) (ms / 60_000L);
            return r.getQuantityString(R.plurals.watermark_interval_minutes, m, number(m));
        }
        if (ms % 1000L == 0) {
            int s = (int) (ms / 1000L);
            return r.getQuantityString(R.plurals.watermark_interval_seconds, s, number(s));
        }
        NumberFormat f = NumberFormat.getNumberInstance();
        f.setMaximumFractionDigits(1);
        return r.getQuantityString(R.plurals.watermark_interval_seconds, 2, f.format(ms / 1000.0));
    }

    private static String number(int n) {
        return NumberFormat.getIntegerInstance().format(n);
    }
}
