package com.fadcam.ui.library;

import android.graphics.Rect;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.fadcam.R;
import com.fadcam.markdoc.DocHit;
import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.TextMeasurer;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1w: the Read page is painted, so a screen reader had nothing to say. This gives it each paragraph, heading and list line
 * in order, and each link as a thing of its own ("the first page, link") that a double tap follows.
 */
final class DocReadAccess extends ExploreByTouchHelper {

    private static final class Part {
        String words = "", link;
        boolean heading;
        float left, top, right, bottom;
    }

    private final DocReadView page;
    private final List<Part> parts = new ArrayList<>();

    DocReadAccess(@NonNull DocReadView page) {
        super(page);
        this.page = page;
    }

    /** The page was laid out anew. */
    void laidOut(@NonNull DocLayout d, @NonNull TextMeasurer m) {
        parts.clear();
        List<DocHit.Link> links = DocHit.links(d, m);
        java.util.Set<Integer> heads = new java.util.HashSet<>();
        for (DocLayout.Heading h : d.headings) heads.add(h.block);
        int next = 0;
        for (int i = 0; i < d.lines.size(); ) {
            int block = d.lines.get(i).block;
            Part p = new Part();
            p.left = d.lines.get(i).left;
            p.right = d.lines.get(i).right;
            p.top = d.lines.get(i).y;
            StringBuilder b = new StringBuilder();
            for (; i < d.lines.size() && d.lines.get(i).block == block; i++) {
                DocLayout.Line line = d.lines.get(i);
                if (line.marker != null && !line.marker.equals("\u2022") && !line.marker.equals("\u25e6")) b.append(line.marker).append(' ');
                float dy = 0f, right = Float.MAX_VALUE;
                for (DocLayout.Run r : line.runs) {
                    if (line.kind == DocLayout.LineKind.TABLE_ROW && (r.dy != dy || r.x > right + r.font.size / 2f)) b.append(' ');   // another cell
                    dy = r.dy;
                    right = r.x + m.width(r.text, r.font);
                    b.append(r.text);
                }
                b.append('\n');
                p.bottom = line.y + line.h;
            }
            p.words = b.toString().trim();
            p.heading = heads.contains(block);
            if (!p.words.isEmpty()) parts.add(p);
            for (; next < links.size() && links.get(next).block == block; next++) {
                DocHit.Link l = links.get(next);
                Part k = new Part();
                k.words = l.words;
                k.link = l.target;
                k.left = l.left;
                k.top = l.top;
                k.right = l.right;
                k.bottom = l.bottom;
                parts.add(k);
            }
        }
        invalidateRoot();
    }

    private boolean inSight(Part p) {
        float s = page.scrolled();
        return p.bottom > s && p.top < s + page.getHeight();
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
        float px = x - page.pad(), py = y + page.scrolled();
        int on = INVALID_ID;
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            if (py < p.top || py > p.bottom || px < p.left || px > p.right) continue;
            on = i;                                                    // a link comes after its paragraph, and lies on it
        }
        return on;
    }

    @Override
    protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
        for (int i = 0; i < parts.size(); i++) if (inSight(parts.get(i))) ids.add(i);
    }

    @Override
    @SuppressWarnings("deprecation") // ExploreByTouchHelper requires parent bounds on every node
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
        node.setClassName(android.widget.TextView.class.getName());
        if (id < 0 || id >= parts.size()) {                            // the words changed under the reader
            node.setContentDescription("");
            node.setBoundsInParent(new Rect(0, 0, 1, 1));
            return;
        }
        Part p = parts.get(id);
        node.setContentDescription(p.link == null ? p.words : page.getResources().getString(R.string.doc_link_named, p.words));
        node.setHeading(p.heading);
        float s = page.scrolled(), pad = page.pad();
        int left = Math.round(p.left + pad), top = Math.round(p.top - s);
        node.setBoundsInParent(new Rect(left, top, Math.max(left + 1, Math.round(p.right + pad)), Math.max(top + 1, Math.round(p.bottom - s))));
        if (p.link != null) node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
        node.setClickable(p.link != null);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
        if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || id < 0 || id >= parts.size() || parts.get(id).link == null) return false;
        page.follow(parts.get(id).link);
        return true;
    }

    @Override
    protected void onPopulateNodeForHost(@NonNull AccessibilityNodeInfoCompat node) {
        node.setScrollable(page.canScrollVertically(1) || page.canScrollVertically(-1));
        if (page.canScrollVertically(1)) node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD);
        if (page.canScrollVertically(-1)) node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD);
    }
}
