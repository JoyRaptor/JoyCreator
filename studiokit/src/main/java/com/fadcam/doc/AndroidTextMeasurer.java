package com.fadcam.doc;

import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;

import cc.joycreator.joybrush.core.markdoc.DocFont;
import cc.joycreator.joybrush.core.markdoc.FontMetrics;
import cc.joycreator.joybrush.core.markdoc.TextMeasurer;

import java.util.HashMap;
import java.util.Map;

/**
 * DOC-1 A1: the engine's measurer on Android. The drawer draws with the very Paint this measured with
 * ({@link #paint}), so a run's measured width is the width it draws. One per thread (Paint is not thread-safe).
 */
public final class AndroidTextMeasurer implements TextMeasurer {

    private final Map<DocFont, Paint> paints = new HashMap<>();
    private final Map<DocFont, FontMetrics> metrics = new HashMap<>();

    /** The Paint for a font: anti-aliased, sub-pixel positions, the family's typeface in its weight and slant. */
    @NonNull
    public Paint paint(@NonNull DocFont f) {
        Paint p = paints.get(f);
        if (p == null) {
            p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            p.setTextSize(f.getSizePx());
            Typeface family = f.getFamily() == DocFont.Family.MONO ? Typeface.MONOSPACE
                    : f.getFamily() == DocFont.Family.SERIF ? Typeface.SERIF : Typeface.SANS_SERIF;
            int style = (f.getBold() ? Typeface.BOLD : 0) | (f.getItalic() ? Typeface.ITALIC : 0);
            p.setTypeface(Typeface.create(family, style));
            paints.put(f, p);
        }
        return p;
    }

    @Override
    public float width(@NonNull String text, @NonNull DocFont font) {
        return paint(font).measureText(text);
    }

    @NonNull
    @Override
    public FontMetrics metrics(@NonNull DocFont font) {
        FontMetrics m = metrics.get(font);
        if (m == null) {
            Paint.FontMetrics fm = paint(font).getFontMetrics();
            m = new FontMetrics(-fm.ascent, fm.descent);
            metrics.put(font, m);
        }
        return m;
    }
}
