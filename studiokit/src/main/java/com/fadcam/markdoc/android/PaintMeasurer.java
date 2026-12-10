package com.fadcam.markdoc.android;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.TextMeasurer;

import java.util.HashMap;
import java.util.Map;

/**
 * DOC-1b: the engine's {@link TextMeasurer} answered by Android paints, one cached paint per font. The drawer paints with the very
 * same paints, so what was measured is what is drawn. A host may give its own body and code faces (a look, slice E1).
 * Not thread-safe: one per drawing thread.
 */
public final class PaintMeasurer implements TextMeasurer {

    /** Line height as a multiple of the face's own ascent + descent (a reading rhythm, not cramped). */
    public static final float LINE = 1.3f;

    private final Typeface body, mono;
    private final Map<Font, TextPaint> paints = new HashMap<>();

    public PaintMeasurer(@Nullable Typeface body, @Nullable Typeface mono) {
        this.body = body != null ? body : Typeface.DEFAULT;
        this.mono = mono != null ? mono : Typeface.MONOSPACE;
    }

    /** The paint for {@code f} (shared: set its colour before each use). */
    @NonNull
    public TextPaint paint(@NonNull Font f) {
        TextPaint p = paints.get(f);
        if (p == null) {
            p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            int style = (f.bold ? Typeface.BOLD : 0) | (f.italic ? Typeface.ITALIC : 0);
            p.setTypeface(Typeface.create(f.mono ? mono : body, style));
            p.setTextSize(f.size);
            paints.put(f, p);
        }
        return p;
    }

    @Override
    public float width(String text, Font font) {
        return paint(font).measureText(text);
    }

    @Override
    public float lineHeight(Font font) {
        Paint.FontMetrics m = paint(font).getFontMetrics();
        return (float) Math.ceil((m.descent - m.ascent) * LINE);
    }

    /** Baseline offset from the top of a line {@code h} tall for {@code f}: the glyphs sit centred in the line. */
    public float baseline(@NonNull Font f, float h) {
        Paint.FontMetrics m = paint(f).getFontMetrics();
        return (h - (m.descent - m.ascent)) / 2f - m.ascent;
    }
}
