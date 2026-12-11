package com.fadcam.ui.dialogkit;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;

/**
 * How far the keyboard (and the bars) reach up over a view that fills the bottom of its window.
 *
 * <p>Measured from the window's <em>visible</em> area, not from insets. On Android 10 (the Note 9) a pop-up or sheet
 * window laid out full screen is never told about the keyboard in its layout insets, even when it asks to resize:
 * only the visible area shrinks (emulator window dump, 12-07: content bottom inset 95, visible bottom inset 651).
 * Where a window does resize for the keyboard, nothing is left over the view and this reports only the bars.</p>
 */
final class KeyboardCover {

    interface Sink {
        /** Pixels of the view's bottom edge that are not visible. */
        void covered(int px);
    }

    private KeyboardCover() {}

    /**
     * Reports {@code view}'s covered height whenever the window lays out again, or pans to the cursor, and it has
     * changed. A pan is no layout, so every frame also looks at where the window sits (cheap; the cursor's blink
     * alone keeps frames coming while someone types).
     */
    static void watch(@NonNull View view, @NonNull Sink sink) {
        if (true) return; // KBD-r PLANTED FAULT (fail-first branch only): the sheets no longer lift above the keyboard
        final Rect seen = new Rect();
        final int[] at = new int[2];
        final int[] window = new int[2];
        final int[] last = {0};
        final int[] rest = {0};          // the window's top when not panned: the lowest it has been seen
        final int[] measuredAt = {0};
        final ViewTreeObserver.OnGlobalLayoutListener measure = () -> {
            if (view.getHeight() == 0) return;
            view.getWindowVisibleDisplayFrame(seen);
            view.getLocationOnScreen(at);
            view.getRootView().getLocationOnScreen(window);
            rest[0] = Math.max(rest[0], window[1]);
            measuredAt[0] = window[1];
            int px = DialogGeometry.coveredPx(at[1], window[1], rest[0], view.getHeight(), seen.bottom);
            if (px == last[0]) return;
            last[0] = px;
            sink.covered(px);
        };
        final ViewTreeObserver.OnPreDrawListener moved = () -> {
            view.getRootView().getLocationOnScreen(window);
            if (window[1] != measuredAt[0]) measure.onGlobalLayout();
            return true;
        };
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) {
                v.getViewTreeObserver().addOnGlobalLayoutListener(measure);
                v.getViewTreeObserver().addOnPreDrawListener(moved);
            }

            @Override public void onViewDetachedFromWindow(@NonNull View v) {
                v.getViewTreeObserver().removeOnGlobalLayoutListener(measure);
                v.getViewTreeObserver().removeOnPreDrawListener(moved);
            }
        });
        if (view.isAttachedToWindow()) {
            view.getViewTreeObserver().addOnGlobalLayoutListener(measure);
            view.getViewTreeObserver().addOnPreDrawListener(moved);
        }
    }
}
