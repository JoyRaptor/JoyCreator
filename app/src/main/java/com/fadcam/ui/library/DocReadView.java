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
    /** DOC-1v: a finger on a link's words; the places heading links left, newest last; where to begin, once laid out. */
    @Nullable private java.util.function.Consumer<String> links;
    private final java.util.ArrayDeque<Float> left = new java.util.ArrayDeque<>();
    @Nullable private String toHeading;
    private float startAt = -1f;
    private final DocReadAccess access = new DocReadAccess(this);

    public DocReadView(@NonNull Context c) {
        super(c);
        androidx.core.view.ViewCompat.setAccessibilityDelegate(this, access);
        fling = new OverScroller(c);
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            private boolean stopping;

            @Override public boolean onDown(@NonNull MotionEvent e) {
                stopping = !fling.isFinished();
                fling.forceFinished(true);
                return true;
            }

            @Override public boolean onSingleTapUp(@NonNull MotionEvent e) {
                String link = stopping ? null : linkAt(e.getX(), e.getY());        // a finger that stops a rolling page follows nothing
                if (link == null || links == null) return false;
                playSoundEffect(android.view.SoundEffectConstants.CLICK);
                links.accept(link);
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

    /** Told the target of a tapped link, as written in the document. */
    public void onLink(@NonNull java.util.function.Consumer<String> l) {
        links = l;
    }

    void follow(@NonNull String link) {
        if (links != null) links.accept(link);
    }

    float scrolled() {
        return scroll;
    }

    float pad() {
        return 16f * getResources().getDisplayMetrics().density;
    }

    @Override
    public boolean canScrollVertically(int way) {
        return way > 0 ? scroll < maxScroll() - 0.5f : scroll > 0.5f;
    }

    /** A screen reader turns the page: most of a screenful, so the last line read stays in sight. */
    @Override
    public boolean performAccessibilityAction(int action, @Nullable android.os.Bundle args) {
        int way = action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1
                : action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -1 : 0;
        if (way == 0) return super.performAccessibilityAction(action, args);
        if (!canScrollVertically(way)) return false;
        fling.forceFinished(true);
        scrollTo(scroll + way * getHeight() * 0.8f);
        access.invalidateRoot();
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED);
        return true;
    }

    @Override
    protected boolean dispatchHoverEvent(@NonNull MotionEvent e) {
        return access.dispatchHoverEvent(e) || super.dispatchHoverEvent(e);
    }

    @Nullable
    private String linkAt(float x, float y) {
        DocPage p = page;
        if (p == null) return null;
        float d = getResources().getDisplayMetrics().density;
        synchronized (p.measurer) {                                    // strips are painted ahead on another thread with it
            return com.fadcam.markdoc.DocHit.linkAt(p.layout, p.measurer, x - 16f * d, y + scroll, 8f * d);
        }
    }

    /** Open at this heading (kept until the page is laid out). */
    public void beginAt(@Nullable String heading) {
        toHeading = heading;
    }

    /** Open this far down, 0 to 1 (the screen was made anew: a turned phone, or Android put it away meanwhile). */
    public void beginAt(float progress) {
        startAt = progress;
    }

    /** Go to a heading by its words, remembering the place left; false when the page has none like it. */
    public boolean goToHeading(@NonNull String heading) {
        int i = headingLike(heading);
        if (i < 0) return false;
        fling.forceFinished(true);
        left.addLast(scroll);
        scrollTo(DocScroll.toHeading(page.layout, getHeight(), i));
        FLog.i(TAG, "at heading " + page.layout.headings.get(i).text);
        return true;
    }

    private int headingLike(String heading) {
        if (page == null) return -1;
        java.util.List<com.fadcam.markdoc.DocLayout.Heading> all = page.layout.headings;
        for (int i = 0; i < all.size(); i++) {
            if (com.fadcam.joyfolder.DocLink.sameHeading(all.get(i).text, heading)) return i;
        }
        return -1;
    }

    /** Back to where the last heading link was tapped; false when there is nowhere to go back to. */
    public boolean goBack() {
        Float to = left.pollLast();
        if (to == null) return false;
        fling.forceFinished(true);
        scrollTo(to);
        return true;
    }

    /** Show these words; the same words again keep the place. */
    public void setText(@NonNull String rel, @NonNull String body) {
        if (body.equals(text)) {
            layOut();                                                  // back from Edit with nothing changed: the page was let go
            return;
        }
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
        left.clear();                                                  // other words: the old places mean nothing in them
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
        if (page != null) startAt = progress();                        // Read again opens where it was left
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
        long began = android.os.SystemClock.elapsedRealtime();
        page = DocPage.of(text, colW, look, measurer, pictures);
        drawer.setDocument(page);
        setBackgroundColor(look.background);                             // the margins match the page
        laidOutWidth = w;
        // new words at the same width: the line being read stays; a turned phone keeps how far down it was
        scroll = was != null && was.layout.width == page.layout.width
                ? Math.min(maxScroll(), DocScroll.carry(was.layout, page.layout, at))
                : DocScroll.atProgress(page.layout, getHeight(), keep);
        if (getHeight() > 0 && startAt >= 0f) {
            scroll = DocScroll.atProgress(page.layout, getHeight(), startAt);
            startAt = -1f;
        }
        if (getHeight() > 0 && toHeading != null) {
            int i = headingLike(toHeading);
            if (i >= 0) scroll = DocScroll.toHeading(page.layout, getHeight(), i);
            FLog.i(TAG, i < 0 ? "no heading like the one asked for" : "at heading " + page.layout.headings.get(i).text);
            toHeading = null;
        }
        FLog.i(TAG, "shown look=" + DocLooks.CLEAN_DARK + " lines=" + page.layout.lines.size()
                + " height=" + Math.round(page.layout.height) + " width=" + Math.round(colW)
                + " ms=" + (android.os.SystemClock.elapsedRealtime() - began));
        synchronized (page.measurer) {
            access.laidOut(page.layout, page.measurer);
        }
        if (com.fadcam.BuildConfig.DEBUG) post(this::logLinks);
        invalidate();
    }

    /** Debug builds: where each link in sight stands on the screen, for scripts that cannot read a drawn page. */
    private void logLinks() {
        if (page == null) return;
        int[] at = new int[2];
        getLocationOnScreen(at);
        float pad = 16f * getResources().getDisplayMetrics().density;
        for (com.fadcam.markdoc.DocLayout.Line line : page.layout.lines) {
            float y = line.y + line.h / 2f - scroll;
            if (y < 0f || y > getHeight()) continue;
            String last = null;
            for (com.fadcam.markdoc.DocLayout.Run r : line.runs) {
                if (r.span == null || r.span.link == null || r.span.image || r.span.link.equals(last)) continue;
                last = r.span.link;
                FLog.i(TAG, "link " + last + " at " + Math.round(at[0] + pad + r.x + r.font.size) + "," + Math.round(at[1] + y));
            }
        }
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
