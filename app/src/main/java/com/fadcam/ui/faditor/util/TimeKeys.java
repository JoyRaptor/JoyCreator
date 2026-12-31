package com.fadcam.ui.faditor.util;

import android.text.InputType;
import android.text.Spanned;
import android.text.method.NumberKeyListener;

import androidx.annotation.NonNull;

/**
 * What a box for a time takes: digits, the point, the comma and the colon, on the phone's number pad. Android's own listener for the
 * same pad throws the point away: "0:01.2" became "0:012" (STU-rangepoint). The box is read by {@link TimeFormatter#parseTimecodeMs}
 * or {@link FlexibleTimeParser}; a comma counts as a point in both.
 */
public final class TimeKeys extends NumberKeyListener {
    private static final char[] TAKEN = "0123456789.,:".toCharArray();
    private final int pad;

    public TimeKeys() { this(InputType.TYPE_CLASS_DATETIME); }

    TimeKeys(int pad) { this.pad = pad; }

    @Override public int getInputType() { return pad; }

    @NonNull @Override protected char[] getAcceptedChars() { return TAKEN; }

    /** The pad has one key for "/" and ":". A slash is nothing in a time, so it is the colon. */
    @Override public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int dstart, int dend) {
        String typed = source.subSequence(start, end).toString();
        if (typed.indexOf('/') < 0) return super.filter(source, start, end, dest, dstart, dend);
        String colon = typed.replace('/', ':');
        CharSequence kept = super.filter(colon, 0, colon.length(), dest, dstart, dend);
        return kept == null ? colon : kept;
    }
}
