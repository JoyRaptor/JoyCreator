package com.fadcam.ui.lobby.arrival;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;

/**
 * How far the keyboard reaches over a view, for a chat inside a room (TAB-1 K7b). Studio's window never resizes or
 * pans for the keyboard (its picture must not move), so it reports nothing, and Android 10 (the Note 9) sends no
 * keyboard insets to such a window. An invisible, zero-width popup that does resize for the keyboard measures it
 * instead; it takes no touches and no focus.
 */
final class KeyboardLift {

    interface Sink {
        /** How far the keyboard reaches up over {@code view} from its bottom edge, px (0: no keyboard). */
        void overlap(int px);
    }

    private KeyboardLift() {}

    /** Starts watching once {@code view} is attached; returns what stops it. */
    @NonNull
    static Runnable watch(@NonNull Activity a, @NonNull View view, @NonNull Sink sink) {
        final View probe = new View(a);
        final PopupWindow pop = new PopupWindow(probe, 0, ViewGroup.LayoutParams.MATCH_PARENT);
        pop.setBackgroundDrawable(new ColorDrawable(0));
        pop.setTouchable(false);
        pop.setFocusable(false);
        pop.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        pop.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        final Rect seen = new Rect();
        final int[] at = new int[2];
        final int[] last = {-1};
        final ViewTreeObserver.OnGlobalLayoutListener measure = () -> {
            probe.getWindowVisibleDisplayFrame(seen);
            view.getLocationOnScreen(at);
            int over = Math.max(0, at[1] + view.getHeight() - seen.bottom);
            // Under a tenth of the view is a navigation bar coming and going, not a keyboard.
            if (over < view.getHeight() / 10) over = 0;
            if (over != last[0]) {
                last[0] = over;
                sink.overlap(over);
            }
        };
        final boolean[] stopped = {false};
        final Runnable show = () -> {
            if (stopped[0] || pop.isShowing() || !view.isAttachedToWindow() || a.isFinishing()) return;
            try {
                pop.showAtLocation(view, Gravity.NO_GRAVITY, 0, 0);
                probe.getViewTreeObserver().addOnGlobalLayoutListener(measure);
            } catch (RuntimeException ignored) {
                // no window to attach to yet (or any more): the chat simply isn't lifted
            }
        };
        view.post(show);
        return () -> {
            stopped[0] = true;
            probe.getViewTreeObserver().removeOnGlobalLayoutListener(measure);
            try { if (pop.isShowing()) pop.dismiss(); } catch (RuntimeException ignored) { }
        };
    }
}
