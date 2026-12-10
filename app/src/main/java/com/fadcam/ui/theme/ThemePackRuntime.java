package com.fadcam.ui.theme;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The chosen theme pack's life in the app (P094). Choosing a pack theme saves its colours beside the choice, so a start
 * never has to read the Joy Creator folder before the first frame; {@link #installIfChosen} applies them before the
 * activity is made. {@link #verify} then checks, off the main thread, that the pack is still installed: if it was
 * removed (or its theme no longer passes the checks) the app goes back to Joy Creator and says so; if the pack's
 * colours changed, the new ones are kept for the next start.
 */
public final class ThemePackRuntime {

    private static final String TAG = "ThemePack";
    /** The chosen pack theme, as its file text ({@link ThemeSpec#toJson}). */
    public static final String PREF_JSON = "app_theme_pack_json";
    /** The chosen pack theme's pack name (for the "pack removed" words). */
    public static final String PREF_PACK = "app_theme_pack_name";

    private static volatile ThemeColors active;
    private static volatile String activeChoice;
    private static final AtomicBoolean checking = new AtomicBoolean(false);
    private static volatile String pendingNotice;

    /** Words to show once the restarted screen is up ("the pack is gone"), or null; cleared by reading. */
    @Nullable
    public static String takePendingNotice() {
        String s = pendingNotice;
        pendingNotice = null;
        return s;
    }

    private ThemePackRuntime() {}

    private static SharedPreferences prefs(Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences;
    }

    /** Before {@code super.onCreate}: when a pack theme is chosen and kept, paint with it. */
    public static void installIfChosen(@NonNull AppCompatActivity a) {
        active = null;
        activeChoice = null;
        try {
            SharedPreferences p = prefs(a);
            String saved = p.getString(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME);
            if (!ThemeChoices.isPack(saved)) return;
            ThemeSpec s = kept(p, saved);
            if (s == null) return;   // applyTheme() then falls back to Joy Creator
            active = s.colors;
            activeChoice = saved;
            ThemePackSkin.install(a, s.colors);
        } catch (RuntimeException e) {
            active = null;
            activeChoice = null;
            FLog.w(TAG, "pack theme not applied", e);
        }
    }

    /** The colours of the pack theme in use, or null when a built-in theme is in use. */
    @Nullable
    public static ThemeColors active() {
        return active;
    }

    /** The saved colours for {@code saved} ("pack:<id>"), or null when there are none or they no longer pass. */
    @Nullable
    static ThemeSpec kept(SharedPreferences p, String saved) {
        String json = p.getString(PREF_JSON, null);
        if (json == null) return null;
        try {
            ThemeSpec s = ThemeSpec.parse(json);
            return (ThemeChoices.PACK_PREFIX + s.id).equals(saved) ? s : null;
        } catch (ThemeSpec.Bad b) {
            return null;
        }
    }

    /** The kept pack theme's name for {@code saved}, or null. */
    @Nullable
    public static String keptName(@NonNull Context c, @Nullable String saved) {
        ThemeSpec s = ThemeChoices.isPack(saved) ? kept(prefs(c), saved) : null;
        return s == null ? null : s.name;
    }

    /** True when {@code saved} is a pack theme whose colours are kept (so it can be applied). */
    public static boolean usable(@NonNull Context c, @Nullable String saved) {
        return ThemeChoices.isPack(saved) && kept(prefs(c), saved) != null;
    }

    /** Remember the pack theme's colours; the caller then saves the choice and recreates, as for a built-in. */
    public static void choose(@NonNull Context c, @NonNull ThemeShelf.Item item) {
        prefs(c).edit().putString(PREF_JSON, item.spec.toJson()).putString(PREF_PACK, item.pack).apply();
    }

    /** Back to Joy Creator (the pack is gone): the choice and the kept colours are cleared. */
    public static void dropToDefault(@NonNull Context c) {
        prefs(c).edit().putString(Constants.PREF_APP_THEME, ThemeChoices.JOY).remove(PREF_JSON).remove(PREF_PACK).apply();
    }

    /**
     * Off the main thread: is the pack theme in use still installed? If not, back to Joy Creator, a plain notice and
     * {@code restart} on the main thread. Does nothing with a built-in theme or when the folder is out of reach.
     */
    public static void verify(@NonNull Activity a, @NonNull Runnable restart) {
        final String choice = activeChoice;
        final ThemeColors using = active;
        if (choice == null || using == null || !checking.compareAndSet(false, true)) return;
        final Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                ThemeShelf shelf = ThemeLibrary.load(app);
                if (shelf == null) return;
                ThemeShelf.Item item = shelf.find(choice);
                if (item == null) {
                    String pack = prefs(app).getString(PREF_PACK, "");
                    a.runOnUiThread(() -> {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        if (!choice.equals(prefs(app).getString(Constants.PREF_APP_THEME, ""))) return;   // changed meanwhile
                        dropToDefault(app);
                        active = null;
                        activeChoice = null;
                        pendingNotice = app.getString(R.string.theme_pack_gone, pack);   // said after the restart
                        restart.run();
                    });
                } else if (!item.spec.colors.equals(using)) {
                    choose(app, item);   // the pack was updated: its new colours from the next start
                }
            } catch (RuntimeException e) {
                FLog.w(TAG, "pack theme check failed", e);
            } finally {
                checking.set(false);
            }
        }, "ThemePackCheck").start();
    }
}
