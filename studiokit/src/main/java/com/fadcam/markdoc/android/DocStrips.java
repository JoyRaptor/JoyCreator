package com.fadcam.markdoc.android;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.annotation.NonNull;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocStyle;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * DOC-1b: a laid-out document kept as horizontal strips (bitmaps {@link #stripH} tall), so scrolling only moves a window over
 * pictures already drawn: no relayout, no text drawing while a strip stays in view. Strips are drawn when first needed and the
 * least recently used are let go past {@link #keep}; a new layout, style or colours start fresh ({@link #set}). A window at a
 * whole-pixel scroll is pixel-identical to drawing it directly. Studio uploads the window as a texture; the prompter and boards
 * blit it. One per document view, one thread.
 */
public final class DocStrips {

    public final int stripH;
    private final int keep;
    private final DocDrawer drawer;
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final LinkedHashMap<Integer, Bitmap> strips = new LinkedHashMap<Integer, Bitmap>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Bitmap> e) {
            if (size() > keep) { e.getValue().recycle(); return true; }
            return false;
        }
    };
    private DocLayout doc;
    private DocStyle style;
    private DocColors colours;
    /** How many strips have been drawn since {@link #set}: a test reads it to prove scrolling reuses them. */
    public int drawn;

    public DocStrips(@NonNull DocDrawer drawer, int stripH, int keep) {
        this.drawer = drawer;
        this.stripH = Math.max(16, stripH);
        this.keep = Math.max(2, keep);
    }

    /** Show this document (a new layout, style or colours drops every strip). */
    public void set(@NonNull DocLayout d, @NonNull DocStyle st, @NonNull DocColors k) {
        if (d == doc && st == style && k == colours) return;
        clear();
        doc = d;
        style = st;
        colours = k;
    }

    /** Let every strip go (the view closed, or the phone asked for memory). */
    public void clear() {
        for (Bitmap b : strips.values()) b.recycle();
        strips.clear();
        drawn = 0;
    }

    public int held() {
        return strips.size();
    }

    /** Draw the window [y, y + h) with its top at the canvas origin. */
    public void draw(@NonNull Canvas c, float y, float h) {
        if (doc == null) return;
        int w = Math.max(1, (int) Math.ceil(doc.width));
        int first = (int) Math.floor(Math.max(0, y) / stripH), last = (int) Math.floor((y + h - 0.001f) / stripH);
        for (int i = first; i <= last; i++) {
            Bitmap b = strip(i, w);
            c.drawBitmap(b, 0, i * (float) stripH - y, blit);
        }
    }

    private Bitmap strip(int i, int w) {
        Bitmap b = strips.get(i);
        if (b != null && !b.isRecycled()) return b;
        b = Bitmap.createBitmap(w, stripH, Bitmap.Config.ARGB_8888);
        drawer.draw(new Canvas(b), doc, style, colours, i * (float) stripH, stripH);
        drawn++;
        strips.put(i, b);
        return b;
    }
}
