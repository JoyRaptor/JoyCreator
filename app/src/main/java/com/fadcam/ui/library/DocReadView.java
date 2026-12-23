package com.fadcam.ui.library;

import android.content.Context;
import android.graphics.Canvas;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.OverScroller;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.doc.AndroidTextMeasurer;
import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.DocScroll;

/**
 * DOC-1c: the document editor's Read side, the words drawn as a page by the shared document drawer (the same engine as
 * the prompter and Studio's document box), in the Clean dark look. A finger scrolls and flings it; nothing here writes.
 * The page is laid out again only when the words or the width change.
 */
public final class DocReadView extends android.view.View {

    static final String TAG = "DocRead";

    private final AndroidTextMeasurer measurer = new AndroidTextMeasurer();
    private final DocDrawer drawer = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
    { drawer.setPaintAhead(true); }                                   // DOC-1b: no strip painted inside a frame
    private final OverScroller fling;
    private final GestureDetector gestures;
    @Nullable private String text;
    @Nullable private DocPage page;
    /** The file the words come from (its pictures are looked for beside it), and the pictures found so far. */
    @NonNull private String rel = "";
    @NonNull private com.fadcam.doc.DocPictures pictures = com.fadcam.doc.DocPictures.NONE;
    private int laidOutWidth = -1;
    private float scroll;

    public DocReadView(@NonNull Context c) {
        super(c);
        fling = new OverScroller(c);
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) {
                fling.forceFinished(true);
                return true;
            }

            @Override public boolean onScroll(@Nullable MotionEvent a, @NonNull MotionEvent b, float dx, float dy) {
                scrollTo(scroll + dy);
                return true;
            }

            @Override public boolean onFling(@Nullable MotionEvent a, @NonNull MotionEvent b, float vx, float vy) {
                fling.fling(0, Math.round(scroll), 0, Math.round(-vy), 0, 0, 0, Math.round(maxScroll()));
                postInvalidateOnAnimation();
                return true;
            }
        });
    }

    /** Show these words; the same words again keep the place. */
    public void setText(@NonNull String rel, @NonNull String body) {
        if (body.equals(text)) return;
        this.rel = rel;
        java.util.List<com.fadcam.markdoc.Block> blocks = com.fadcam.markdoc.MdParser.parse(body);
        if (com.fadcam.doc.DocPictures.wanted(blocks)) {
            pictures = com.fadcam.doc.DocPictures.last(rel);
            com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
                com.fadcam.doc.DocPictures got = com.fadcam.doc.DocPictures.read(getContext(), rel, blocks);
                post(() -> {
                    if (!body.equals(text) || got == pictures) return;
                    pictures = got;
                    laidOutWidth = -1;
                    layOut();
                });
            });
        }
        boolean first = text == null;
        text = body;
        laidOutWidth = -1;
        if (first) scroll = 0f;
        layOut();
    }

    /** How far down the page is, 0 to 1 (for the switch back to Edit and for tests). */
    public float progress() {
        return page == null ? 0f : DocScroll.progress(page.layout, getHeight(), scroll);
    }

    /** Lines laid out, or 0 before the first layout. */
    public int lineCount() {
        return page == null ? 0 : page.layout.lines.size();
    }

    /** Give the drawer's strips back (the editor went to Edit or closed). */
    public void releaseStrips() {
        drawer.release();
        laidOutWidth = -1;
        page = null;
    }

    private void layOut() {
        int w = getWidth();
        if (w <= 0 || text == null) return;
        if (page != null && w == laidOutWidth) return;
        float pad = 16f * getResources().getDisplayMetrics().density;
        float colW = Math.max(1f, w - 2f * pad);
        DocLook look = DocLooks.byId(DocLooks.CLEAN_DARK);
        // a look is proportions of the width; here the body is 16 dp, as the plain editor's 15 sp words read
        float base = look.style(colW).base / look.bodyScale;
        look.bodyScale *= (16f * getResources().getDisplayMetrics().density) / Math.max(1f, base);
        float keep = progress();
        DocPage was = page;
        float at = scroll;
        page = DocPage.of(text, colW, look, measurer, pictures);
        drawer.setDocument(page);
        setBackgroundColor(look.background);                             // the margins match the page
        laidOutWidth = w;
        // new words at the same width: the line being read stays; a turned phone keeps how far down it was
        scroll = was != null && was.layout.width == page.layout.width
                ? Math.min(maxScroll(), DocScroll.carry(was.layout, page.layout, at))
                : DocScroll.atProgress(page.layout, getHeight(), keep);
        FLog.i(TAG, "shown look=" + DocLooks.CLEAN_DARK + " lines=" + page.layout.lines.size()
                + " height=" + Math.round(page.layout.height) + " width=" + Math.round(colW));
        invalidate();
    }

    private float maxScroll() {
        return page == null ? 0f : DocScroll.max(page.layout, getHeight());
    }

    private void scrollTo(float y) {
        float m = maxScroll();
        scroll = Math.max(0f, Math.min(m, y));
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        layOut();
        scrollTo(scroll);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        if (fling.computeScrollOffset()) {
            scrollTo(fling.getCurrY());
            postInvalidateOnAnimation();
        }
        DocPage p = page;
        if (p == null) return;
        float pad = 16f * getResources().getDisplayMetrics().density;
        c.save();
        c.translate(pad, 0f);
        drawer.draw(c, scroll, getHeight());
        c.restore();
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        boolean used = gestures.onTouchEvent(e);
        return used || super.onTouchEvent(e);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        drawer.release();
    }
}
