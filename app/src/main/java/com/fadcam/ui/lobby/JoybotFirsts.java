package com.fadcam.ui.lobby;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the rest of the app reports a first (first drawing, first export, first project) for Joybot's show-off
 * (BOT5-d). A leaf on purpose: Studio's own code (StudioLayerOrder, ExportService) calls it, and Studio's JVM test
 * harnesses compile those with no Android views, so this class must never reach JoybotView or anything that draws
 * (12-10: calling {@link JoybotShowOff} from StudioLayerOrder broke the Studio CI suite "lane" with 99 errors).
 *
 * <p>The first is remembered once ever in {@link JoybotMilestones}' store. If an animated Joybot is on screen,
 * {@link JoybotShowOff} has registered a listener and he shows off now; otherwise the first waits for his next landing.</p>
 */
public final class JoybotFirsts {
    private JoybotFirsts() {}

    public static final String FIRST_DRAWING = JoybotMilestones.FIRST_DRAWING;
    public static final String FIRST_EXPORT = JoybotMilestones.FIRST_EXPORT;
    public static final String FIRST_PROJECT = JoybotMilestones.FIRST_PROJECT;

    static final String PREFS = "joybot_showoff";

    /** Told on the main thread when a first is new; set by JoybotShowOff while a Joybot is on screen. */
    interface Listener { void reached(@NonNull JoybotMilestones.Store store, @NonNull String key); }

    @Nullable static volatile Listener listener;

    /** {@code key} just happened. The first time ever it is kept for Joybot to show off; after that nothing. Any thread. */
    public static void reached(@NonNull Context context, @NonNull String key) {
        // Never break the caller (it is making a project or finishing an export): a first that can't be remembered is
        // dropped. 12-10: Studio's lane harness has a Context with no preferences and newProject threw.
        JoybotMilestones.Store s = store(context);
        if (s == null) return;
        try {
            if (!JoybotMilestones.reach(s, key)) return;
        } catch (RuntimeException e) {
            return;
        }
        android.util.Log.i("JoybotLife", "milestone " + key + ": show off when he can");
        new Handler(Looper.getMainLooper()).post(() -> {
            Listener l = listener;
            if (l != null) l.reached(s, key);
        });
    }

    /** The once-ever store, or null when this Context has no preferences (a JVM harness stub). */
    @Nullable
    static JoybotMilestones.Store store(@NonNull Context c) {
        Context app = c.getApplicationContext();
        final SharedPreferences p = (app != null ? app : c).getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (p == null) return null;
        return new JoybotMilestones.Store() {
            @Nullable @Override public String get(@NonNull String key) { return p.getString(key, null); }
            @Override public void put(@NonNull String key, @Nullable String value) {
                p.edit().putString(key, value).apply();   // null removes it (and the JVM harness stub has no remove)
            }
        };
    }
}
