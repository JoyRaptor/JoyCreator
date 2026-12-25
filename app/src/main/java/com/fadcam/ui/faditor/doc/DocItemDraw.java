package com.fadcam.ui.faditor.doc;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.DocObject;

import cc.joycreator.webpage.WebPageFile;
import cc.joycreator.webpage.WebPageMark;
import cc.joycreator.webpage.WebPageStrips;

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
        draw(c, page, w, drawer, headings, back, under, null, 0L);
    }

    /** As above, with the marker on {@code d}'s sentences as it stands at {@code localMs} (a saved web page, P120). */
    static void draw(@NonNull Canvas c, @NonNull DocPage page, @NonNull DocWindow w, @Nullable DocDrawer drawer,
                     @Nullable DocDrawer.HeadingPictures headings, @Nullable Bitmap back, int under, @Nullable DocObject d, long localMs) {
        int save = c.save();
        c.clipRect(0f, 0f, w.boxW, w.boxH);
        if (back != null && (under >>> 24) != 0) c.drawColor(under);
        if (back != null && !back.isRecycled()) c.drawBitmap(back, null, new RectF(0f, 0f, w.boxW, w.boxH), BACK);
        c.scale(w.scale, w.scale);
        c.translate(-w.x0, 0f);
        if (drawer != null) {
            if (drawer.page() != page) drawer.setDocument(page);
            drawer.draw(c, w.scroll, w.viewH);
        } else {
            c.translate(0f, -w.scroll);
            c.clipRect(w.x0, w.scroll, w.x0 + w.viewW, w.scroll + w.viewH);
            DocDrawer.paintRange(c, page, headings, w.scroll, w.scroll + w.viewH);
        }
        if (d != null && page.strips instanceof WebPageStrips) {
            if (drawer != null) c.translate(0f, -w.scroll);
            mark(c, ((WebPageStrips) page.strips).file, d.keys().get(DocObject.MARK), localMs);
        }
        c.restoreToCount(save);
    }

    private static void mark(@NonNull Canvas c, @NonNull WebPageFile file, @Nullable KeyframeTrack marks, long localMs) {
        if (marks == null) return;
        Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        pen.setColor(WebPageMark.COLOUR);
        java.util.Set<Integer> done = new java.util.HashSet<>();                       // marked twice is not twice as yellow
        for (Keyframe k : marks.keyframes) {
            int n = Math.round(k.value);
            if (k.timeMs > localMs || file.sentence(n) == null || !done.add(n)) continue;
            for (float[] r : WebPageMark.at(file.sentence(n).boxes, file.passage(n).rtl(), k.timeMs, localMs)) c.drawRect(r[0], r[1], r[2], r[3], pen);
        }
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
        draw(c, page, w, null, headings, back, under, d, localMs);
        c.restoreToCount(save);
        return true;
    }
}
