package com.fadcam.ui.faditor.doc;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.ui.faditor.model.DocObject;

/**
 * DOC-1j: the preview's view of a Studio document object. The overlay layer sizes and places it like a picture (height =
 * the item's size of the frame, width from the keyed aspect); this draws the window {@link DocWindow} picks at the playhead,
 * from the shared drawer's strips. Until the page is read it shows the look's page colour, so the box is there to grab.
 */
public final class DocBoxView extends android.view.View {

    private final DocDrawer drawer = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
    { drawer.setPaintAhead(true); }                       // DOC-1b: no strip painted inside a frame while it scrolls
    private final Paint blank = new Paint();
    @Nullable private DocPage page;
    @Nullable private DocObject doc;
    @Nullable private DocDrawer.HeadingPictures headings;
    private long localMs, timelineMs;
    @NonNull private String itemId = "";
    @Nullable private com.fadcam.ui.faditor.model.Timeline timeline;
    private int under;

    public DocBoxView(@NonNull Context c) {
        super(c);
        blank.setColor(0x66101114);
        setWillNotDraw(false);
    }

    /** The page to draw (null while it is read). */
    public void setPage(@Nullable DocPage p) {
        if (p == page) return;
        page = p;
        if (p != null) drawer.setDocument(p);
        invalidate();
    }

    /** DOC-1m: the pictures its headings wear (null = plain); baked into the strips as they are painted. */
    public void setHeadings(@Nullable DocDrawer.HeadingPictures h) {
        if (h == headings) return;
        headings = h;
        drawer.setHeadingPictures(h);
        invalidate();
    }

    /** DOC-1m: the page colour painted under a VisLab look's picture (0 = none). */
    public void setUnderColour(int colour) {
        if (colour == under) return;
        under = colour;
        invalidate();
    }

    /** A heading picture arrived: paint the strips again with it. The main thread. */
    public void headingsReady() {
        if (headings == null) return;
        drawer.invalidate();
        invalidate();
    }

    @Nullable
    public DocPage page() {
        return page;
    }

    /**
     * What to show: the object, the item-local time of the playhead, and (DOC-1m) the item's id, the playhead's timeline
     * time and the timeline its VisLab background hears. Redraws only on a change.
     */
    public void bind(@NonNull DocObject d, long localMs, @NonNull String itemId, long timelineMs,
                     @Nullable com.fadcam.ui.faditor.model.Timeline tl) {
        boolean same = doc != null && localMs == this.localMs && timelineMs == this.timelineMs
                && itemId.equals(this.itemId) && doc.equals(d);
        doc = d.copy();
        this.localMs = localMs;
        this.timelineMs = timelineMs;
        this.itemId = itemId;
        timeline = tl;
        if (!same) invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        DocPage p = page;
        DocObject d = doc;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (p == null || d == null) {
            c.drawRect(0, 0, w, h, blank);
            return;
        }
        // the view is the box: its height is the box height, the aspect gives the same width the layer gave it
        // DOC-1m: a VisLab look behind the words: its newest picture, and a request for this moment (redraws when it is in)
        android.graphics.Bitmap back = d.visLook == null ? null
                : DocVisBack.preview(getContext(), itemId, d, timeline, timelineMs, w, h, this::invalidate);
        DocItemDraw.draw(c, p, DocWindow.at(p.layout, d, h, localMs), drawer, null, back, under, d, localMs);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        drawer.release();
        if (page != null) drawer.setDocument(page);   // strips come back as they are drawn again
    }
}
