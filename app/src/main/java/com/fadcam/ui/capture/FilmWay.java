package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Point;
import android.view.Display;
import android.view.WindowManager;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.opengl.PhoneHold;

/**
 * Which way up the next film is: it follows the phone in the hand (also with the screen's turning locked), unless one way was
 * chosen for good on the camera's page. The button on the picture turns it at once; that holds until the phone is next turned.
 * A film that runs is never turned: the callers ask only between takes.
 */
final class FilmWay {
    private static final String AGAINST = "film_way_turned_at";       // how the phone was held when the button was used

    private FilmWay() {}

    static boolean follows(@NonNull SharedPreferencesManager p) { return p.isVideoOrientationFollowing(); }

    /** Chosen on the page: from now on the phone decides. */
    static void follow(@NonNull Context c, @NonNull SharedPreferencesManager p) {
        p.sharedPreferences.edit().putBoolean(SharedPreferencesManager.PREF_VIDEO_ORIENTATION_FOLLOWS, true).remove(AGAINST).apply();
        sync(c, p);
    }

    /** The film as the phone is held now; true when that turned it. */
    static boolean sync(@NonNull Context c, @NonNull SharedPreferencesManager p) {
        if (!follows(p) || !PhoneHold.known()) return false;
        int hold = PhoneHold.lastRead();
        if (p.sharedPreferences.getInt(AGAINST, -1) == hold) return false;
        p.sharedPreferences.edit().remove(AGAINST).apply();
        boolean sideways = (hold % 180 != 0) != wideByNature(c);
        if (sideways != upright(p)) return false;
        p.followVideoOrientation(sideways);
        return true;
    }

    /** The button: the other way, now. */
    static void turn(@NonNull SharedPreferencesManager p) {
        boolean sideways = upright(p);
        if (!follows(p)) {
            p.setVideoOrientation(sideways ? SharedPreferencesManager.ORIENTATION_LANDSCAPE : SharedPreferencesManager.ORIENTATION_PORTRAIT);
            return;
        }
        p.sharedPreferences.edit().putInt(AGAINST, PhoneHold.lastRead()).apply();
        p.followVideoOrientation(sideways);
    }

    private static boolean upright(SharedPreferencesManager p) {
        return !SharedPreferencesManager.ORIENTATION_LANDSCAPE.equals(p.getVideoOrientation());
    }

    /** A tablet is wide as it is usually held. */
    private static boolean wideByNature(Context c) {
        Display d = ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
        Point s = new Point();
        d.getRealSize(s);
        return d.getRotation() % 2 == 0 ? s.x > s.y : s.y > s.x;
    }
}
