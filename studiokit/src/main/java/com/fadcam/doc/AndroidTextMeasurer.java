package com.fadcam.doc;

import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;

import com.fadcam.markdoc.TextMeasurer;

import java.util.HashMap;
import java.util.Map;

/**
 * DOC-1 A1: the engine's measurer on Android. The drawer draws with the very Paint this measured with ({@link #paint}),
 * so a run's measured width is the width it draws. {@link #lineHeight} is the font's own (ascent + descent); a look's
 * line spacing is laid on by {@code DocLook.measurer}. One per thread (Paint is not thread-safe).
 */
public final class AndroidTextMeasurer implements TextMeasurer {

    private final Map<Font, Paint> paints = new HashMap<>();
    private final Map<Font, float[]> metrics = new HashMap<>();
    /** Words come again and again: a book is measured in its few thousand different ones, not in all of them (12-24). */
    private final Map<Font, Map<String, Float>> widths = new HashMap<>();
    private static final int WORD = 20, WORDS = 8192;

    /** The Paint for a font: anti-aliased, sub-pixel positions, the face's typeface in its weight and slant. */
    @NonNull
    public Paint paint(@NonNull Font f) {
        Paint p = paints.get(f);
        if (p == null) {
            p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            p.setTextSize(f.size);
            Typeface family = f.mono || f.face == Face.MONO ? Typeface.MONOSPACE
                    : f.face == Face.SERIF ? Typeface.SERIF : Typeface.SANS_SERIF;
            int style = (f.bold ? Typeface.BOLD : 0) | (f.italic ? Typeface.ITALIC : 0);
            p.setTypeface(Typeface.create(family, style));
            paints.put(f, p);
        }
        return p;
    }

    @Override
    public float width(@NonNull String text, @NonNull Font font) {
        if (text.length() > WORD) return paint(font).measureText(text);
        Map<String, Float> known = widths.get(font);
        if (known == null) widths.put(font, known = new HashMap<>());
        Float w = known.get(text);
        if (w == null) {
            if (known.size() >= WORDS) known.clear();
            known.put(text, w = paint(font).measureText(text));
        }
        return w;
    }

    @Override
    public float lineHeight(@NonNull Font font) {
        float[] m = metrics(font);
        return m[0] + m[1];
    }

    /** Ascent above the baseline, as a positive distance. */
    public float ascent(@NonNull Font font) {
        return metrics(font)[0];
    }

    /** Descent below the baseline. */
    public float descent(@NonNull Font font) {
        return metrics(font)[1];
    }

    private float[] metrics(Font font) {
        float[] m = metrics.get(font);
        if (m == null) {
            Paint.FontMetrics fm = paint(font).getFontMetrics();
            m = new float[]{-fm.ascent, fm.descent};
            metrics.put(font, m);
        }
        return m;
    }
}
