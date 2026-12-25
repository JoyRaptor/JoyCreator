package cc.joycreator.webpage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import java.util.List;

/** A saved page, whole, inside something that scrolls. A tap picks the sentence under it; a screen reader reads each one. */
final class WebPageView extends View {

    private final WebPageFile file;
    private final WebPageStrips strips;
    private final Paint pen = new Paint(Paint.FILTER_BITMAP_FLAG), marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Rect clip = new Rect();
    private final Access access;
    private final Runnable changed;
    private int picked = -1;
    private float downX, downY;

    WebPageView(@NonNull Context c, @NonNull WebPageFile file, @NonNull Runnable changed) {
        super(c);
        this.file = file;
        this.changed = changed;
        strips = new WebPageStrips(file);
        marker.setColor(WebPageMark.COLOUR);
        access = new Access();
        ViewCompat.setAccessibilityDelegate(this, access);
    }

    /** The sentence picked, or -1. */
    int picked() { return picked; }

    void pick(int n) {
        picked = file.sentence(n) == null ? -1 : n;
        invalidate();
        access.invalidateRoot();
        changed.run();
    }

    private float scale() { return getWidth() / (float) WebPageFile.WIDTH; }

    /** Where sentence {@code n} begins, in this view's own px. */
    int top(int n) { return file.sentence(n) == null ? 0 : Math.round(file.sentence(n).top() * scale()); }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, Math.round(file.height * width / (float) WebPageFile.WIDTH));
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        c.getClipBounds(clip);
        c.scale(scale(), scale());
        float from = clip.top / scale(), to = clip.bottom / scale();
        for (int i = Math.max(0, (int) (from / WebPageFile.STRIP)); i < file.strips() && i * WebPageFile.STRIP < to; i++) {
            float y = i * WebPageFile.STRIP;
            r.set(0, y, WebPageFile.WIDTH, y + file.stripHeight(i));
            Bitmap b = strips.strip(i);
            if (b == null) c.drawColor(Color.WHITE);
            else c.drawBitmap(b, null, r, pen);
        }
        WebPageText.Sentence s = file.sentence(picked);
        if (s != null) for (float[] m : WebPageMark.at(s.boxes, false, 0, WebPageMark.SWEEP_MS)) c.drawRect(m[0], m[1], m[2], m[3], marker);
    }

    /** The sentence at a place in this view, or -1; a finger may miss by a little. */
    private int at(float x, float y) {
        float px = x / scale(), py = y / scale(), near = 24 * getResources().getDisplayMetrics().density / scale();
        int best = -1;
        for (int n = 0; n < file.sentences(); n++) {
            WebPageText.Sentence s = file.sentence(n);
            if (py < s.top() - near || py > s.bottom() + near) continue;
            for (int[] b : s.boxes) {
                float dx = Math.max(0, Math.max(b[0] - px, px - b[0] - b[2])), dy = Math.max(0, Math.max(b[1] - py, py - b[1] - b[3]));
                float away = (float) Math.hypot(dx, dy);
                if (away < near || away == 0) { near = away; best = n; }
            }
        }
        return best;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP
                && Math.hypot(e.getX() - downX, e.getY() - downY) < ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
            int n = at(downX, downY);
            if (n >= 0) {
                pick(n);
                performClick();
            }
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override protected boolean dispatchHoverEvent(MotionEvent e) { return access.dispatchHoverEvent(e) || super.dispatchHoverEvent(e); }

    private final class Access extends ExploreByTouchHelper {

        Access() { super(WebPageView.this); }

        @Override protected int getVirtualViewAt(float x, float y) {
            int n = at(x, y);
            return n < 0 ? INVALID_ID : n;
        }

        @Override protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
            Rect seen = new Rect();
            if (!getLocalVisibleRect(seen)) return;
            for (int n = 0; n < file.sentences(); n++) {
                WebPageText.Sentence s = file.sentence(n);
                if (s.bottom() * scale() > seen.top && s.top() * scale() < seen.bottom) ids.add(n);
            }
        }

        @Override
        @SuppressWarnings("deprecation") // ExploreByTouchHelper requires parent bounds on every node
        protected void onPopulateNodeForVirtualView(int n, @NonNull AccessibilityNodeInfoCompat node) {
            WebPageText.Sentence s = file.sentence(n);
            if (s == null) {
                node.setContentDescription("");
                node.setBoundsInParent(new Rect(0, 0, 1, 1));
                return;
            }
            node.setContentDescription(file.words(n));
            node.setHeading(file.passage(n).level > 0);
            node.setSelected(n == picked);
            node.setClickable(true);
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
            int left = Integer.MAX_VALUE, right = 0;
            for (int[] b : s.boxes) { left = Math.min(left, b[0]); right = Math.max(right, b[0] + b[2]); }
            int l = Math.round(left * scale()), t = Math.round(s.top() * scale());
            node.setBoundsInParent(new Rect(l, t, Math.max(l + 1, Math.round(right * scale())), Math.max(t + 1, Math.round(s.bottom() * scale()))));
        }

        @Override protected boolean onPerformActionForVirtualView(int n, int action, @Nullable Bundle args) {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || file.sentence(n) == null) return false;
            pick(n);
            return true;
        }
    }
}
