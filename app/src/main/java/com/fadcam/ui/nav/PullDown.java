package com.fadcam.ui.nav;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

/**
 * Swipe down anywhere on the lobby to search (NAV_SPEC P2). A frame around the lobby's own view
 * that watches every touch on its way in and takes only a clearly downward drag: sideways drags
 * stay with the marquee and the recents strip, taps and holds with whatever they land on, and a
 * child that has claimed its gesture (the floor fan, a scroller) is never interrupted.
 */
public final class PullDown extends FrameLayout {

    /** How far down the finger must travel, in dp, before the palette opens. */
    public static final float PULL_DP = 64f;

    private final Runnable onPull;
    private final int slop;
    private final float pull;
    private float x0, y0;
    private boolean armed, fired;

    private PullDown(@NonNull Context c, @NonNull Runnable onPull) {
        super(c);
        this.onPull = onPull;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        pull = PULL_DP * c.getResources().getDisplayMetrics().density;
    }

    /** {@code content} wrapped so a downward swipe on it runs {@code onPull}; ids inside are found as before. */
    @NonNull
    public static View wrap(@NonNull View content, @NonNull Runnable onPull) {
        PullDown frame = new PullDown(content.getContext(), onPull);
        frame.addView(content, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return frame;
    }

    /** True when a drag of ({@code dx}, {@code dy}) from the start is a pull down, not a scroll or a tap. */
    static boolean isPull(float dx, float dy, float pullPx) {
        return dy >= pullPx && dy > 2f * Math.abs(dx);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return watch(e);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // Nothing under the finger took the touch (a bare stretch of the lobby): watch it here too.
        watch(e);
        return true;
    }

    private boolean watch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX();
                y0 = e.getY();
                armed = true;
                fired = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!armed) return fired;
                float dx = e.getX() - x0, dy = e.getY() - y0;
                if (Math.abs(dx) > 2 * slop && Math.abs(dx) > dy) { armed = false; return false; }   // sideways: not ours
                if (dy < -slop) { armed = false; return false; }                                     // upward: not ours
                if (isPull(dx, dy, pull)) {
                    armed = false;
                    fired = true;
                    onPull.run();
                    return true;    // the child under the finger gets a cancel, so no stray tap
                }
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                armed = false;
                return fired;
            default:
                return fired;
        }
    }

    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        if (disallow) armed = false;     // a child claimed this gesture: leave it alone
        super.requestDisallowInterceptTouchEvent(disallow);
    }
}
