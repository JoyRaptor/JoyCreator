package com.fadcam.forensics.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.fadcam.R;

/**
 * As one of the app's tabs, the tab bar lies over the foot of Detect's page, and a message ("1 file saved in …") lay on it.
 * This marks that strip the way Studio's and the Story Board's bars are marked ({@code dialogkit_keep_clear}), so the
 * dialog kit's banner stands above it. Nothing is drawn and nothing takes a finger.
 */
final class DetectFoot {
    private DetectFoot() {}

    /** {@code page}: a frame or a constraint layout that reaches the foot of the screen. */
    static void keepClear(@NonNull ViewGroup page) {
        View strip = new View(page.getContext());
        strip.setId(R.id.dialogkit_keep_clear);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        strip.setVisibility(View.GONE);
        ViewGroup.LayoutParams p;
        if (page instanceof ConstraintLayout) {
            ConstraintLayout.LayoutParams c = new ConstraintLayout.LayoutParams(1, 1);
            c.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
            c.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
            p = c;
        } else if (page instanceof FrameLayout) {
            p = new FrameLayout.LayoutParams(1, 1, Gravity.BOTTOM);
        } else {
            return;
        }
        page.addView(strip, p);
        page.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int over = under(page);
            boolean shown = strip.getVisibility() == View.VISIBLE;
            if (over > 0 ? shown && strip.getLayoutParams().height == over : !shown) return;
            page.post(() -> {
                if (over > 0) {
                    strip.getLayoutParams().height = over;
                    strip.setLayoutParams(strip.getLayoutParams());
                }
                strip.setVisibility(over > 0 ? View.VISIBLE : View.GONE);
            });
        });
    }

    /** How much of the page's foot the app's tab bar covers, px. */
    private static int under(@NonNull View page) {
        View tabs = page.getRootView().findViewById(R.id.nav_container);
        if (tabs == null || !tabs.isShown()) return 0;
        int[] a = new int[2], b = new int[2];
        tabs.getLocationInWindow(a);
        page.getLocationInWindow(b);
        return Math.max(0, b[1] + page.getHeight() - a[1]);
    }
}
