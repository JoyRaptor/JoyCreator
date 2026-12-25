package com.fadcam.ui;

import android.content.Context;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;

import java.text.SimpleDateFormat;
import java.util.Locale;

/** Times of day the way this phone writes them: 24 hours or 12, and day and month in the language's own order. */
public final class ClockWords {

    private ClockWords() { }

    /** {@code day}: which day parts go with the time, in any order ("MMMd", "MMMdy", or "" for the time alone). */
    @NonNull
    public static SimpleDateFormat dayAndTime(@NonNull Context c, @NonNull String day) {
        Locale l = Locale.getDefault();
        return new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, day + (DateFormat.is24HourFormat(c) ? "Hm" : "hm")), l);
    }
}
