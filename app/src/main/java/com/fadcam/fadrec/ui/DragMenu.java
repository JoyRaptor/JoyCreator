package com.fadcam.fadrec.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import com.fadcam.R;

/**
 * The floating menu, dragged by any part of it, its buttons too: a finger that moves drags, one that does not presses.
 * A menu too tall for the screen still scrolls up and down; it is then dragged sideways.
 */
public final class DragMenu extends FrameLayout {
    private OnTouchListener drag;
    private float x0, y0;

    public DragMenu(Context c, AttributeSet a) { super(c, a); }

    @Override public void setOnTouchListener(OnTouchListener l) {
        drag = l;
        super.setOnTouchListener(l);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (drag == null) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            x0 = e.getRawX();
            y0 = e.getRawY();
            drag.onTouch(this, e);      // only notes where it began; a button under the finger still gets its press
            return false;
        }
        if (e.getActionMasked() != MotionEvent.ACTION_MOVE) return false;
        float dx = Math.abs(e.getRawX() - x0), dy = Math.abs(e.getRawY() - y0);
        if (Math.max(dx, dy) <= ViewConfiguration.get(getContext()).getScaledTouchSlop()) return false;
        return dx > dy || !scrolls();
    }

    private boolean scrolls() {
        View list = findViewById(R.id.expandableContent);
        return list != null && list.isShown() && (list.canScrollVertically(1) || list.canScrollVertically(-1));
    }
}
