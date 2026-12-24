package com.fadcam.ui.a11y;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.fadcam.R;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * A pad that is dragged, worked without a finger on it (ACC-1b): a screen reader is offered Left, Right, Up and Down (and what
 * else the pad can do, as Let go) and told where it stands; a keyboard's arrows do the same.
 */
public final class PadSteps {
    private PadSteps() { }

    /** One step: dx -1 left, 1 right; dy -1 up, 1 down. False when it is at the edge already. */
    public interface Way {
        boolean go(int dx, int dy);
    }

    /** Something else the pad does, offered while {@code shown}. */
    public static final class More {
        final int id;
        @StringRes final int words;
        final BooleanSupplier shown;
        final Runnable run;

        public More(int id, @StringRes int words, @NonNull BooleanSupplier shown, @NonNull Runnable run) {
            this.id = id;
            this.words = words;
            this.shown = shown;
            this.run = run;
        }
    }

    /** Each way: the action's id, its words, dx, dy. */
    public static final int[][] WAYS = {
            {R.id.pad_left, R.string.pad_left, -1, 0}, {R.id.pad_right, R.string.pad_right, 1, 0},
            {R.id.pad_up, R.string.pad_up, 0, -1}, {R.id.pad_down, R.string.pad_down, 0, 1}};

    public static void on(@NonNull View pad, @NonNull Supplier<CharSequence> where, @NonNull Way way, @NonNull More... more) {
        pad.setFocusable(true);
        ViewCompat.setAccessibilityDelegate(pad, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View v, @NonNull AccessibilityNodeInfoCompat i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setStateDescription(where.get());
                addWays(v, i);
                for (More m : more) if (m.shown.getAsBoolean()) i.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(m.id, v.getContext().getString(m.words)));
            }

            @Override
            public boolean performAccessibilityAction(@NonNull View v, int action, @Nullable Bundle args) {
                int[] w = way(action);
                if (w != null) return tell(way.go(w[2], w[3]));
                for (More m : more) {
                    if (m.id != action) continue;
                    m.run.run();
                    return tell(true);
                }
                return super.performAccessibilityAction(v, action, args);
            }

            private boolean tell(boolean moved) {
                if (moved) pad.announceForAccessibility(where.get());
                return moved;
            }
        });
        pad.setOnKeyListener((v, key, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            switch (key) {                                                      // at the edge the arrow goes on to the next control
                case KeyEvent.KEYCODE_DPAD_LEFT: return way.go(-1, 0);
                case KeyEvent.KEYCODE_DPAD_RIGHT: return way.go(1, 0);
                case KeyEvent.KEYCODE_DPAD_UP: return way.go(0, -1);
                case KeyEvent.KEYCODE_DPAD_DOWN: return way.go(0, 1);
                default: return false;
            }
        });
    }

    public static void addWays(@NonNull View v, @NonNull AccessibilityNodeInfoCompat i) {
        for (int[] w : WAYS) i.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(w[0], v.getContext().getString(w[1])));
    }

    /** The way this action goes, or null when it is another action. */
    @Nullable
    public static int[] way(int action) {
        for (int[] w : WAYS) if (w[0] == action) return w;
        return null;
    }

    /** "50% to the right, 25% up"; x and y from -1 to 1, y growing downward. */
    @NonNull
    public static String where(@NonNull View v, double x, double y) {
        int h = (int) Math.round(x * 100), d = (int) Math.round(y * 100);
        String side = h == 0 ? "" : v.getContext().getString(h < 0 ? R.string.textlab_light_at_left : R.string.textlab_light_at_right, Math.abs(h));
        String tall = d == 0 ? "" : v.getContext().getString(d < 0 ? R.string.textlab_light_at_up : R.string.textlab_light_at_down, Math.abs(d));
        if (side.isEmpty() && tall.isEmpty()) return v.getContext().getString(R.string.textlab_light_at_middle);
        return side.isEmpty() || tall.isEmpty() ? side + tall : side + ", " + tall;
    }
}
