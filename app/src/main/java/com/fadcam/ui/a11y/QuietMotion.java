package com.fadcam.ui.a11y;

import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.NonNull;

/**
 * DUMP-1 (12-16): ambient motion that never stops must not keep telling accessibility "content changed".
 *
 * <p>Every change of a view's scale, translation, rotation or alpha reports a subtree change, sent at most every
 * 100 ms. A drift that moves a picture on every frame (the lobby hero) therefore sends one every 100 ms forever, the
 * screen never goes quiet, and anything that waits for a quiet screen before reading it (`uiautomator dump`, test
 * tools, some accessibility services) waits forever: on the Note 9 the lobby's dump said "could not get idle state"
 * four times in four. Nothing is lost by dropping these reports: the moving view is decoration with nothing to read,
 * and the motion itself is drawn as before. Joybot's own view does the same for his parts (BOT2-e, {@code JoybotView}).</p>
 *
 * <p>{@link #hush} drops only {@code TYPE_WINDOW_CONTENT_CHANGED} reports that come from the one moving child; the
 * host's other children (labels, buttons) report as always.</p>
 */
public final class QuietMotion {

    private QuietMotion() {}

    /** Stops {@code moving}'s content-change reports at {@code host}, its parent. */
    public static void hush(@NonNull ViewGroup host, @NonNull View moving) {
        host.setAccessibilityDelegate(new Hush(moving));
    }

    /** True when the report should be dropped: a content change sent by the moving view itself. */
    static boolean drops(@NonNull View moving, View child, int eventType) {
        return child == moving && eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
    }

    private static final class Hush extends View.AccessibilityDelegate {
        private final View moving;

        Hush(@NonNull View moving) { this.moving = moving; }

        @Override
        public boolean onRequestSendAccessibilityEvent(@NonNull ViewGroup host, @NonNull View child,
                                                       @NonNull AccessibilityEvent event) {
            if (drops(moving, child, event.getEventType())) return false;
            return super.onRequestSendAccessibilityEvent(host, child, event);
        }
    }
}
