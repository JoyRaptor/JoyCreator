package com.fadcam.ui.lobby.hero;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

/**
 * The shade over a room's example (a demo clip or a live one): the box's own dark edges, and a soft dark band behind the
 * words in the middle, so they read over any picture ({@link HeroDemo#contrast}). The rest of the picture is untouched.
 * Shared by every room without anything of the person's own, so they look like one family.
 */
public final class HeroWords extends Drawable {

    /** How far the band fades out above and below the words. */
    private static final float FADE_DP = 34f;

    private final Drawable edges;
    @Nullable private final View words;
    private final float fade;
    private final Paint band = new Paint();
    private int madeTop = -1, madeBottom = -1;

    /** @param edges the box's usual edge shade; @param words the line in the middle, or null when there is none */
    public HeroWords(@NonNull Drawable edges, @Nullable View words, float density) {
        this.edges = edges;
        this.words = words;
        this.fade = FADE_DP * density;
    }

    @Override
    public void draw(@NonNull Canvas c) {
        edges.setBounds(getBounds());
        edges.draw(c);
        if (words == null || words.getVisibility() != View.VISIBLE || words.getHeight() <= 0) return;
        int top = words.getTop(), bottom = words.getBottom();
        float from = top - fade, to = bottom + fade;
        if (top != madeTop || bottom != madeBottom) {
            madeTop = top;
            madeBottom = bottom;
            int dark = Studio.alpha(Studio.GROUND, HeroDemo.BAND_ALPHA), none = Studio.alpha(Studio.GROUND, 0);
            float a = fade / (to - from);
            band.setShader(new LinearGradient(0, from, 0, to, new int[]{none, dark, dark, none},
                    new float[]{0f, a, 1f - a, 1f}, Shader.TileMode.CLAMP));
        }
        c.drawRect(getBounds().left, from, getBounds().right, to, band);
    }

    @Override public void setAlpha(int alpha) { /* fixed look */ }
    @Override public void setColorFilter(@Nullable ColorFilter cf) { /* fixed look */ }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
