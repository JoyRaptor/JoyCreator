package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * VOX-3f: the sound effects' own icons (the owner's picks, 12-22), drawn at 20 dp in the colour of the text they sit
 * with. An effect without one of its own keeps its icon-font glyph ({@link SoundEffectsTab#entryIcon}).
 */
public final class SoundIcon {
    private static final int SIZE_DP = 20;

    private SoundIcon() {}

    /** The drawing for a picker entry's key (a clean-up chain's name is its entry's key), or 0. */
    static int of(@Nullable String key) {
        if (key == null) return 0;
        switch (key) {
            case "voice_all": return com.fadcam.studiokit.R.drawable.ic_fx_do_it_all;
            case "voice_noise": return com.fadcam.studiokit.R.drawable.ic_fx_noise;
            case "voice_wind": return com.fadcam.studiokit.R.drawable.ic_fx_wind;
            case "voice_echo": return com.fadcam.studiokit.R.drawable.ic_fx_room_echo;
            case "voice_room": return com.fadcam.studiokit.R.drawable.ic_fx_hum;
            case "voice_mic": return com.fadcam.studiokit.R.drawable.ic_fx_mic_polish;
            case "normalize": return com.fadcam.studiokit.R.drawable.ic_fx_loudness;
            case "eq": return com.fadcam.studiokit.R.drawable.ic_fx_eq;
            case "tone": return com.fadcam.studiokit.R.drawable.ic_fx_tone;
            case "echo": return com.fadcam.studiokit.R.drawable.ic_fx_echo;
            case "reverb": return com.fadcam.studiokit.R.drawable.ic_fx_reverb;
            default: return 0;
        }
    }

    /** "icon  words" for a button; just the words for an entry with no icon at all. */
    @NonNull
    static CharSequence label(@NonNull Context ctx, @NonNull String key, @NonNull String words) {
        int art = of(key);
        if (art == 0) return SoundEffectsTab.withIcon(ctx, SoundEffectsTab.entryIcon(key), words);
        return new SpannableStringBuilder(only(ctx, art, SIZE_DP)).append("  ").append(words);
    }

    /** One drawing as text, so a button that colours its text colours the icon with it. */
    @NonNull
    public static CharSequence only(@NonNull Context ctx, int art, int sizeDp) {
        Drawable d = ctx.getDrawable(art);
        if (d == null) return "";
        d = d.mutate();
        int px = dp(ctx, sizeDp);
        d.setBounds(0, 0, px, px);
        Spannable s = new SpannableStringBuilder("\u25A1");   // one character for the span to stand on
        s.setSpan(new Drawn(d), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** Draws a white drawing in the text's own colour, centred on the line's letters. */
    private static final class Drawn extends ReplacementSpan {
        private final Drawable d;

        Drawn(Drawable d) { this.d = d; }

        @Override public int getSize(@NonNull Paint p, CharSequence t, int a, int b, @Nullable Paint.FontMetricsInt line) {
            int h = d.getBounds().height();
            Paint.FontMetricsInt now = p.getFontMetricsInt();
            int middle = (now.ascent + now.descent) / 2;
            if (line != null) {   // room for it, without moving the words
                line.ascent = line.top = Math.min(now.ascent, middle - h / 2);
                line.descent = line.bottom = Math.max(now.descent, middle + h - h / 2);
            }
            return d.getBounds().width();
        }

        @Override public void draw(@NonNull Canvas c, CharSequence t, int a, int b, float x, int top, int y, int bottom, @NonNull Paint p) {
            Paint.FontMetricsInt now = p.getFontMetricsInt();
            d.setTint(p.getColor());
            c.save();
            c.translate(x, y + (now.ascent + now.descent) / 2f - d.getBounds().height() / 2f);
            d.draw(c);
            c.restore();
        }
    }

    static int dp(@NonNull Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
