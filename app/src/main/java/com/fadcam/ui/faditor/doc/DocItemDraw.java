package com.fadcam.ui.faditor.doc;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.ui.faditor.model.DocObject;

/**
 * DOC-1j: draws a Studio document object's window onto a canvas whose (0, 0) is the box's top-left corner and whose units are
 * frame px. The export paints straight from the page (sharp at any size); the preview hands in its {@link DocDrawer} so a
 * frame only places strip pictures. Both go through the same {@link DocWindow}, so they show the same part of the page.
 */
public final class DocItemDraw {

    private static final Paint BACK = new Paint(Paint.FILTER_BITMAP_FLAG);

    private DocItemDraw() {}

    /**
     * Draw window {@code w} of {@code page}; {@code drawer} null paints directly (the export, with {@code headings}: the
     * heading pictures, DOC-1m), else from its strips (which hold their own heading pictures). {@code back}: a VisLab
     * look's picture of this moment (DOC-1m), stretched over the whole box behind the words, on {@code under} (the page's
     * colour, 0 = none: the look then sits on the video); null = none.
     */
    public static void draw(@NonNull Canvas c, @NonNull DocPage page, @NonNull DocWindow w, @Nullable DocDrawer drawer,
                            @Nullable DocDrawer.HeadingPictures headings, @Nullable Bitmap back, int under) {
        int save = c.save();
        c.clipRect(0f, 0f, w.boxW, w.boxH);
        if (back != null && (under >>> 24) != 0) c.drawColor(under);
        if (back != null && !back.isRecycled()) c.drawBitmap(back, null, new RectF(0f, 0f, w.boxW, w.boxH), BACK);
        c.scale(w.scale, w.scale);
        c.translate(-w.x0, 0f);
        if (drawer != null) {
            if (drawer.page() != page) drawer.setDocument(page);
            drawer.draw(c, w.scroll, w.viewH);
            float end = drawer.stripsEnd() - w.scroll;
            if (end < w.viewH) {                    // a short page in a tall box: its colour goes on to the bottom, as in the film
                Paint rest = new Paint();
                rest.setColor(page.look.background);
                c.drawRect(0f, end, page.layout.width, w.viewH, rest);
            }
        } else {
            c.translate(0f, -w.scroll);
            c.clipRect(w.x0, w.scroll, w.x0 + w.viewW, w.scroll + w.viewH);
            DocDrawer.paintRange(c, page, headings, w.scroll, w.scroll + w.viewH);
        }
        c.restoreToCount(save);
    }

    /** The box size of {@code d} at {@code localMs} when it is {@code boxH} tall: {width, height} px (for its VisLab picture). */
    @NonNull
    public static int[] boxSize(@NonNull DocPage page, @NonNull DocObject d, float boxH, long localMs) {
        DocWindow w = DocWindow.at(page.layout, d, boxH, localMs);
        return new int[]{Math.max(1, Math.round(w.boxW)), Math.max(1, Math.round(w.boxH))};
    }

    /**
     * The export's whole draw for one item: the box centred on {@code (cx, cy)} frame px, {@code boxH} tall, turned by
     * {@code rotDeg}, faded by {@code opacity}, its headings wearing {@code headings}
     * (null = plain), over {@code back} (a VisLab look's picture, null = none) on {@code under} (the page colour, 0 = none).
     * False when there is nothing to draw.
     */
    public static boolean drawOnFrame(@NonNull Canvas c, @NonNull DocPage page, @NonNull DocObject d,
                                      @Nullable DocDrawer.HeadingPictures headings, @Nullable Bitmap back, int under, long localMs,
                                      float cx, float cy, float boxH, float rotDeg, float opacity) {
        if (opacity <= 0.001f || boxH <= 0.5f) return false;
        DocWindow w = DocWindow.at(page.layout, d, boxH, localMs);
        int save = c.save();
        c.rotate(rotDeg, cx, cy);
        c.translate(cx - w.boxW / 2f, cy - w.boxH / 2f);
        if (opacity < 0.999f) c.saveLayerAlpha(0f, 0f, w.boxW, w.boxH, Math.round(opacity * 255f));
        draw(c, page, w, null, headings, back, under);
        c.restoreToCount(save);
        return true;
    }
}
