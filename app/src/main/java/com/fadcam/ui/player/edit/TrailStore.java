package com.fadcam.ui.player.edit;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Keeps the player toolkit's {@link EditTrail} on the phone (PTK-trail): which copies it made and from what, so the
 * cleanup offer can only ever name its own copies. Any thread; one trail for the app.
 */
public final class TrailStore {

    private static final String PREFS = "player_edit_trail";
    private static final String KEY = "trail";
    /** Recent work only: the oldest links go past this many. */
    private static final int MAX_LINKS = 400;

    public interface Change {
        void apply(@NonNull EditTrail t);
    }

    private TrailStore() {}

    @NonNull
    public static synchronized EditTrail read(@NonNull Context c) {
        return EditTrail.load(prefs(c).getString(KEY, ""));
    }

    /** Changes the trail and saves it, in one step. */
    public static synchronized void change(@NonNull Context c, @NonNull Change ch) {
        EditTrail t = read(c);
        ch.apply(t);
        t.trim(MAX_LINKS);
        prefs(c).edit().putString(KEY, t.save()).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
