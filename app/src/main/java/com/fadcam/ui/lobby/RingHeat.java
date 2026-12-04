package com.fadcam.ui.lobby;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.ui.lobby.arrival.ArrivalSettings;

/**
 * How hot Joybot's resting rings burn: the user's Faint ⇄ Red-hot choice in "How Joybot arrives" (UI-DIALOGS §K,
 * owner's pick 12-04: default Faint; it applies in pop-ups and everywhere else he rests).
 *
 * <p>From the options page ({@code tasks/design/DIALOG-redesign-options.html}, "Ring heat"): faint is a thin ring at
 * about 35% with no glow; red-hot is a white-hot core in a magenta glow, at full strength. The look before the choice
 * existed sat between the two. Only his resting (calm) rings follow it, in his own view and in the arrival stage's calm
 * phase, so the hand-over from the stage to his seat does not change the rings. His thruster in flight and his sparks
 * stay as they are (the owner asked for the sparks back on 12-04).</p>
 */
public final class RingHeat {

    private RingHeat() {}

    private static final long FRESH_MS = 1000L;
    private static volatile boolean hot;
    private static volatile long readAt = Long.MIN_VALUE / 2;

    /** The user's choice, read at most once a second, so a switch flipped beside him shows within a second. */
    public static boolean hot(@NonNull Context c) {
        long now = SystemClock.uptimeMillis();
        if (now - readAt >= FRESH_MS) {
            readAt = now;
            hot = ArrivalSettings.ringsHot(c);
        }
        return hot;
    }

    /** A ring's opacity as it is born (the page: faint .35, red-hot 1). */
    public static float peak(boolean hot) { return hot ? 1f : .35f; }

    /** Its line width against the old look's (faint: a hairline). */
    public static float line(boolean hot) { return hot ? 1.15f : .5f; }

    /** Its glow against the old look's (faint: none). */
    public static float glow(boolean hot) { return hot ? 1.6f : 0f; }

    /** How white its core starts before cooling to pink (red-hot: white-hot; faint: pink throughout). */
    public static float white(boolean hot) { return hot ? 1f : .15f; }
}
