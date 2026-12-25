package com.fadcam.ui;

import android.app.Activity;
import android.app.Application;
import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.os.LocaleList;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.fadcam.Constants;

import java.util.Locale;

/**
 * The language picked in the app, for every screen of it. It used to reach only {@link com.fadcam.MainActivity}: with
 * German picked on an English phone the lobby was German and Studio, Backup and every other room English.
 *
 * <p>Android 13 and later keep an app's own language themselves (notifications and services too). Before that AppCompat
 * does it for its screens, and the few plain ones are told as they are made. Nothing picked: the phone's language.
 */
public final class AppLanguage {

    private AppLanguage() { }

    /** From the app's start: before any screen. */
    public static void onAppStart(@NonNull Application app) {
        String code = picked(app);
        if (code != null) set(app, code);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity a, @Nullable Bundle saved) {
                String now = picked(a);
                if (a instanceof AppCompatActivity || now == null) return;
                Resources r = a.getResources();
                Locale want = new Locale(now);
                if (want.getLanguage().equals(r.getConfiguration().getLocales().get(0).getLanguage())) return;
                Configuration c = new Configuration(r.getConfiguration());      // everything else as it is: text size, density
                c.setLocale(want);
                r.updateConfiguration(c, r.getDisplayMetrics());
            }

            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityResumed(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle out) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    /**
     * Make {@code code} ("de") the whole app's language. True when that changed something: the screens that are open are
     * then made again by Android or AppCompat, and the caller does nothing more.
     */
    public static boolean set(@NonNull Context c, @NonNull String code) {
        if (picked(c) == null) return false;
        Locale want = new Locale(code);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager m = c.getSystemService(LocaleManager.class);
            if (m == null) return false;
            // the phone's own language is no choice of its own: "en" would lose the phone's en-GB dates
            LocaleList system = m.getSystemLocales();
            boolean same = !system.isEmpty() && system.get(0).getLanguage().equals(want.getLanguage());
            LocaleList list = same ? LocaleList.getEmptyLocaleList() : new LocaleList(want);
            if (list.equals(m.getApplicationLocales())) return false;
            m.setApplicationLocales(list);
            return true;
        }
        boolean same = Resources.getSystem().getConfiguration().getLocales().get(0).getLanguage().equals(want.getLanguage());
        LocaleListCompat list = same ? LocaleListCompat.getEmptyLocaleList() : LocaleListCompat.create(want);
        if (list.equals(AppCompatDelegate.getApplicationLocales())) return false;
        Locale.setDefault(same ? Resources.getSystem().getConfiguration().getLocales().get(0) : want);
        AppCompatDelegate.setApplicationLocales(list);
        return true;
    }

    /** The language picked in the app, or null while the phone's own is used. */
    @Nullable
    private static String picked(@NonNull Context c) {
        SharedPreferences p = c.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        String code = p.getString(Constants.LANGUAGE_KEY, null);
        return code == null || code.isEmpty() ? null : code;
    }
}
