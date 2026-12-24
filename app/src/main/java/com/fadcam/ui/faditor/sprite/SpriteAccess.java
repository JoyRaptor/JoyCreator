package com.fadcam.ui.faditor.sprite;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.RangeInfoCompat;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** Sprite Lab's drag-only controls for someone who has the screen read out (ACC-1). */
final class SpriteAccess {

    private SpriteAccess() {}

    /** A pill one drags to count and taps for more: the reader's swipes up and down count, its double tap taps. */
    static void counter(@NonNull View pill, @NonNull String name, int most, @NonNull IntSupplier count,
                        @NonNull IntConsumer set, @NonNull Runnable tap) {
        ViewCompat.setAccessibilityDelegate(pill, new AccessibilityDelegateCompat() {
            @Override public void onInitializeAccessibilityNodeInfo(@NonNull View v, @NonNull AccessibilityNodeInfoCompat node) {
                super.onInitializeAccessibilityNodeInfo(v, node);
                int now = count.getAsInt();
                node.setClassName(android.widget.SeekBar.class.getName());
                node.setContentDescription(name);
                node.setStateDescription(String.valueOf(now));
                node.setRangeInfo(RangeInfoCompat.obtain(RangeInfoCompat.RANGE_TYPE_INT, 0, most, now));
                node.setClickable(true);
                node.addAction(AccessibilityActionCompat.ACTION_CLICK);
                if (now < most) node.addAction(AccessibilityActionCompat.ACTION_SCROLL_FORWARD);
                if (now > 0) node.addAction(AccessibilityActionCompat.ACTION_SCROLL_BACKWARD);
            }

            @Override public boolean performAccessibilityAction(@NonNull View v, int action, Bundle args) {
                int now = count.getAsInt();
                if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) tap.run();
                else if (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD && now < most) set.accept(now + 1);
                else if (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD && now > 0) set.accept(now - 1);
                else return super.performAccessibilityAction(v, action, args);
                return true;
            }
        });
    }
}
