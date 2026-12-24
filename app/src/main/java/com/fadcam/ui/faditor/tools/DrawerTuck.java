package com.fadcam.ui.faditor.tools;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A low drawer (beside the picture's small window on a phone on its side there is about 200 dp): its name line rides up out of
 * the way as the tab under it is scrolled, the tab strip stays at the top edge, the close button never leaves its corner, and the
 * grip is one line instead of two. Nothing is laid out again while a finger scrolls: the body lies under the name line from the
 * start, with that much room above its first row, and the two header lines are only moved.
 */
final class DrawerTuck {
    /** A panel lower than this tucks. */
    static final int LOW_DP = 280;

    private final LinearLayout drawer;
    private final LinearLayout nameLine;
    private final LinearLayout tabLine;
    private final ViewGroup body;
    private final View close;
    private final LinearLayout grip;
    private final View more;
    private final View pill;
    private final int gripPad, gripLeast, namePad, tabPad;
    private int height;
    private boolean on;

    DrawerTuck(@NonNull LinearLayout drawer, @NonNull LinearLayout nameLine, @NonNull LinearLayout tabLine, @NonNull ViewGroup body, @NonNull View close,
               @NonNull LinearLayout grip, @NonNull View more, @NonNull View pill) {
        this.drawer = drawer;
        this.nameLine = nameLine;
        namePad = nameLine.getPaddingEnd();
        tabPad = tabLine.getPaddingEnd();
        this.tabLine = tabLine;
        this.body = body;
        this.close = close;
        this.grip = grip;
        this.more = more;
        this.pill = pill;
        gripPad = grip.getPaddingTop();
        gripLeast = grip.getMinimumHeight();
        // Bigger letters make the line higher than it was taken for.
        nameLine.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (on && b > t && b - t != height) v.post(this::again);
        });
    }

    boolean on() { return on; }

    /** Room a tab leaves above its first row: the name line's height, 0 in a drawer that does not tuck. */
    int room() { return on ? height : 0; }

    void set(boolean tuck, @Nullable ScrollView tab) {
        on = tuck;
        height = nameLine.getHeight() > 0 ? nameLine.getHeight() : nameLine.getMinimumHeight();
        pin(tuck);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) body.getLayoutParams();
        if (lp.topMargin != -room()) {
            lp.topMargin = -room();
            body.setLayoutParams(lp);
        }
        // Over the body, which begins under them: taps on the tabs are the tabs'.
        nameLine.setTranslationZ(tuck ? 1f : 0f);
        tabLine.setTranslationZ(tuck ? 1f : 0f);
        int pad = tuck ? gripPad / 2 : gripPad;
        grip.setPadding(0, pad, 0, pad);
        // As high with the pill as with MORE: the tab takes what it leaves, and MORE coming after that was cut by the edge.
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        more.measure(any, any);
        grip.setMinimumHeight(tuck ? Math.max(gripLeast, more.getMeasuredHeight() + 2 * pad) : gripLeast);
        if (tuck) grip.measure(any, any);
        else pill.setVisibility(View.VISIBLE);
        fit(tab);
    }

    /**
     * The close button out of the name line and into the drawer's top corner, over both lines, which leave it its place there.
     * It is the drawer's first child and takes no height, so the lines begin where they did.
     */
    private void pin(boolean tuck) {
        ViewGroup home = tuck ? drawer : nameLine;
        if (close.getParent() != home) {
            if (close.getParent() != null) ((ViewGroup) close.getParent()).removeView(close);
            if (tuck) drawer.addView(close, 0); else nameLine.addView(close);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, tuck ? height : ViewGroup.LayoutParams.WRAP_CONTENT);
        if (tuck) {
            lp.gravity = Gravity.END;
            lp.bottomMargin = -height;
            lp.setMarginEnd(namePad);
        }
        close.setLayoutParams(lp);
        close.setTranslationZ(tuck ? 2f : 0f);
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        close.measure(any, any);
        int closeWide = close.getMeasuredWidth();
        nameLine.setPaddingRelative(nameLine.getPaddingStart(), 0, namePad + (tuck ? closeWide : 0), 0);
        tabLine.setPaddingRelative(tabLine.getPaddingStart(), 0, tabPad + (tuck ? closeWide : 0), 0);
    }

    /** It lies over the others and takes no height of its own. */
    boolean over(@NonNull View child) { return on && child == close; }

    /** A tab's scrolling body, new or known: its room at the top, and the two lines where its scroll puts them. */
    void fit(@Nullable ScrollView tab) {
        if (tab != null && tab.getPaddingTop() != room()) {
            tab.setClipToPadding(false);
            tab.setPadding(0, room(), 0, 0);
        }
        at(tab == null || body.getVisibility() != View.VISIBLE ? 0 : tab.getScrollY());
    }

    /** The tab is scrolled this far down. */
    void at(int scrolled) {
        int up = Math.max(0, Math.min(scrolled, room()));
        nameLine.setTranslationY(-up);
        tabLine.setTranslationY(-up);
        nameLine.setAlpha(up == 0 ? 1f : 1f - up / (float) height);
        nameLine.setVisibility(up > 0 && up >= height ? View.INVISIBLE : View.VISIBLE);
    }

    /** One line at the bottom edge: MORE while there is more, else the grip's pill. */
    void more(boolean there) {
        if (on) pill.setVisibility(there ? View.GONE : View.VISIBLE);
    }

    private void again() {
        View tab = body.getChildCount() > 0 ? body.getChildAt(body.getChildCount() - 1) : null;
        set(on, tab instanceof ScrollView ? (ScrollView) tab : null);
    }
}
