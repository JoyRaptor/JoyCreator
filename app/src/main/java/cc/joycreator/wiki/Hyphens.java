package cc.joycreator.wiki;

import android.graphics.Paint;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.util.Locale;

/**
 * Where a language would hyphenate a word, asked of Android's own rules. Studio draws its texts itself and only breaks at spaces,
 * so the place is asked for here and the hyphen becomes part of the text.
 */
final class Hyphens {

    private Hyphens() { }

    /** How many letters stand before the hyphen when at most {@code room} pixels are free; 0 when Android has no rule for the word. */
    static int at(@NonNull String word, @NonNull TextOverlayItem like, float fontPx, float room, @NonNull Locale locale) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);   // as TextBoxRenderer draws
        p.setTypeface(TextOverlayItem.typefaceFor(like.getFontFamily(), like.isBold(), like.isItalic()));
        p.setTextSize(Math.max(1f, fontPx));
        p.setTextLocale(locale);
        float hyphen = p.measureText("-");
        // A word too wide is broken by Android without rules too, at the last letter that fits. Only a break it makes elsewhere
        // when asked to hyphenate is one of the language's.
        for (int width = (int) room, tries = 0; width > fontPx * 2f && tries < 6; width -= Math.round(fontPx * 0.4f), tries++) {
            int with = firstLine(word, p, width, Layout.HYPHENATION_FREQUENCY_FULL);
            if (with <= 0 || with >= word.length() || with == firstLine(word, p, width, Layout.HYPHENATION_FREQUENCY_NONE)) continue;
            if (p.measureText(word, 0, with) + hyphen <= room) return with;
        }
        return 0;
    }

    private static int firstLine(String word, TextPaint p, int width, int hyphenation) {
        return StaticLayout.Builder.obtain(word, 0, word.length(), p, width)
                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(hyphenation)
                .build().getLineEnd(0);
    }
}
