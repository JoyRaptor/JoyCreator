package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.livepage.LivePage;

/**
 * What the camera sees and the film leaves out, at half strength, as Studio shows what hangs over its canvas: the page's own
 * print is laid over it at the other half, so the live picture itself is drawn once and costs nothing more.
 */
final class CutVeil extends View {
    private final Path cut = new Path();
    private final RectF all = new RectF(), film = new RectF();

    CutVeil(@NonNull Context c) {
        super(c);
        cut.setFillType(Path.FillType.EVEN_ODD);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Both in this view's own pixels: the whole picture, and the film in it. */
    void around(float l, float t, float r, float b, float fl, float ft, float fr, float fb) {
        if (all.left == l && all.top == t && all.right == r && all.bottom == b
                && film.left == fl && film.top == ft && film.right == fr && film.bottom == fb) return;
        all.set(l, t, r, b);
        film.set(fl, ft, fr, fb);
        float corner = LivePage.corner(getContext());
        cut.reset();
        cut.setFillType(Path.FillType.EVEN_ODD);
        cut.addRect(all, Path.Direction.CW);        // the picture under it is rounded by itself
        cut.addRoundRect(film, corner, corner, Path.Direction.CW);
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        int back = c.save();
        c.clipPath(cut);
        c.saveLayerAlpha(all, 255 - LivePage.CUT_ALPHA);
        LivePage.print(this, c);
        c.restoreToCount(back);
    }
}
