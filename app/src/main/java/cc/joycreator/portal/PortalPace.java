package cc.joycreator.portal;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * How fast the touchpads push a computer's pointer: his own factor for each computer, one for the touchpads that stand by
 * themselves and one for the live screen, over a start that suits how large that computer's screen is.
 */
final class PortalPace {

    static final double LEAST = .3, MOST = 4;
    /** What the menus offer, in percent. */
    static final int[] STEPS = {50, 70, 85, 100, 120, 150, 200, 300};

    private PortalPace() { }

    /** A touchpad by itself moves so many points for a finger's way: on a screen with more of them that is a shorter way. */
    static double start(double wide, boolean live) {
        double k = Math.sqrt(Math.max(1920, Math.min(7680, wide)) / 1920);
        return live ? 1 / k : k;
    }

    /** Three fingers slid this far, in dp. */
    static double slid(double pace, double dx) {
        return Math.max(LEAST, Math.min(MOST, pace * Math.exp(dx / 170)));
    }

    /** What is shown and kept: whole steps of five, so that 100 is found again. */
    static int percent(double pace) {
        return (int) Math.round(pace * 20) * 5;
    }

    private static SharedPreferences kept(@NonNull Context c) {
        return c.getSharedPreferences("portal_omnibar", Context.MODE_PRIVATE);
    }

    static double of(@NonNull Context c, String id, boolean live) {
        return kept(c).getInt((live ? "pace_live:" : "pace:") + id, 100) / 100.0;
    }

    static void keep(@NonNull Context c, String id, boolean live, double pace) {
        kept(c).edit().putInt((live ? "pace_live:" : "pace:") + id, percent(Math.max(LEAST, Math.min(MOST, pace)))).apply();
    }

    static double wide(@NonNull Context c, String id) {
        return kept(c).getInt("wide:" + id, 1920);
    }

    static void wide(@NonNull Context c, String id, double wide) {
        if (wide > 0 && Math.round(wide) != kept(c).getInt("wide:" + id, 1920)) {
            kept(c).edit().putInt("wide:" + id, (int) Math.round(wide)).apply();
        }
    }
}
