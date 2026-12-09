package com.fadcam.ui.faditor.sprite;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.ScrollView;

import androidx.annotation.NonNull;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * P060: the Lab's bench scroller, taught to turn pages. A sideways swipe anywhere on the bench moves to the
 * next or previous pane ({@link PaneSwipe}); it only WATCHES the touches, so taps, number pills and vertical
 * scrolling work exactly as before. A gesture a control already took (a number pill being dragged, a clip
 * chip being carried: {@code busy}) never turns a page.
 */
final class SwipePaneScroll extends ScrollView {
    private final String[] order;
    private final Supplier<String> current;
    private final Consumer<String> show;
    private final BooleanSupplier busy;
    private final float minPx;
    private float downX, downY;
    private long downAt;
    private boolean tainted;

    SwipePaneScroll(@NonNull Context c, @NonNull String[] order, @NonNull Supplier<String> current,
                    @NonNull Consumer<String> show, @NonNull BooleanSupplier busy) {
        super(c);
        this.order = order;
        this.current = current;
        this.show = show;
        this.busy = busy;
        this.minPx = 56f * c.getResources().getDisplayMetrics().density;
    }

    /** Every control that drags sideways (number pills, chips being carried, the nudge pads) asks its parents to keep out. */
    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        if (disallow) tainted = true;
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downAt = e.getEventTime();
                tainted = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                tainted = true;   // two fingers are a pinch or a two-handed drag, never a page turn
                break;
            default:
                break;
        }
        boolean handled = super.dispatchTouchEvent(e);
        if (busy.getAsBoolean()) tainted = true;
        if (e.getActionMasked() == MotionEvent.ACTION_UP && !tainted) {
            String to = PaneSwipe.target(order, current.get(), e.getX() - downX, e.getY() - downY,
                    e.getEventTime() - downAt, minPx);
            if (to != null) show.accept(to);
        }
        return handled;
    }
}
