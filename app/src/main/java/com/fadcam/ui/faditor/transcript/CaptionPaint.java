package com.fadcam.ui.faditor.transcript;

import android.graphics.Paint;
import android.text.TextPaint;

import androidx.annotation.NonNull;

/** The paint every caption drawer measures and draws words with. */
public final class CaptionPaint {

    private CaptionPaint() {}

    /**
     * Letters as wide as their size says. By default each letter's step is rounded to a whole pixel, so a line was up to
     * a hundredth wider or narrower in the small preview than in the film, and one that just fitted wrapped in one of
     * the two (12-24).
     */
    @NonNull
    public static TextPaint text() {
        return new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
    }
}
