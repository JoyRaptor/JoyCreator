package com.fadcam.shortcuts;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.AppIconChoices;

import java.util.ArrayList;
import java.util.List;

/** The icon and name Joy Creator stands under on the home screen. Each is a way in of its own in the manifest; one is on. */
public enum AppIcon {
    JOY(Constants.APP_ICON_DEFAULT, "SplashActivity", R.string.theme_joycreator, R.mipmap.ic_launcher),
    NOTES(Constants.APP_ICON_NOTES, "MainActivity.NotesIcon", R.string.app_icon_notes, R.mipmap.ic_launcher_notes),
    CALCULATOR(Constants.APP_ICON_CALCULATOR, "MainActivity.CalculatorIcon", R.string.app_icon_calculator, R.mipmap.ic_launcher_calculator),
    CLOCK(Constants.APP_ICON_CLOCK, "MainActivity.ClockIcon", R.string.app_icon_clock, R.mipmap.ic_launcher_clock),
    WEATHER(Constants.APP_ICON_WEATHER, "MainActivity.WeatherIcon", R.string.app_icon_weather, R.mipmap.ic_launcher_weather),
    BLANK(Constants.APP_ICON_BLACK, "MainActivity.BlackIcon", R.string.app_icon_blank, R.mipmap.ic_launcher_black),
    // No longer offered (AppIconChoices); whoever has one keeps it.
    MINIMAL(Constants.APP_ICON_MINIMAL, "MainActivity.MinimalIcon", R.string.app_icon_minimal, R.mipmap.ic_launcher_minimal),
    ALTERNATIVE(Constants.APP_ICON_ALTERNATIVE, "MainActivity.AlternativeIcon", R.string.app_icon_alternative, R.mipmap.ic_launcher_2),
    FADED(Constants.APP_ICON_FADED, "MainActivity.FadedIcon", R.string.app_icon_faded, R.mipmap.ic_launcher_faded),
    PAKISTAN(Constants.APP_ICON_PAKISTAN, "MainActivity.PakistanIcon", R.string.app_icon_pakistan, R.mipmap.ic_launcher_pakistan),
    NOOR(Constants.APP_ICON_NOOR, "MainActivity.NoorIcon", R.string.app_icon_noor, R.mipmap.ic_launcher_noor),
    BAT(Constants.APP_ICON_BAT, "MainActivity.BatIcon", R.string.app_icon_bat, R.mipmap.ic_launcher_bat),
    REDBINARY(Constants.APP_ICON_REDBINARY, "MainActivity.RedBinaryIcon", R.string.app_icon_redbinary, R.mipmap.ic_launcher_redbinary),
    FOOTBALL(Constants.APP_ICON_FOOTBALL, "MainActivity.FootballIcon", R.string.app_icon_football, R.mipmap.ic_launcher_football),
    CAR(Constants.APP_ICON_CAR, "MainActivity.CarIcon", R.string.app_icon_car, R.mipmap.ic_launcher_car),
    JET(Constants.APP_ICON_JET, "MainActivity.JetIcon", R.string.app_icon_jet, R.mipmap.ic_launcher_jet);

    @NonNull public final String key;
    /** What our own pages call it. */
    public final int name, picture;
    private final String door;

    AppIcon(String key, String door, int name, int picture) {
        this.key = key;
        this.door = door;
        this.name = name;
        this.picture = picture;
    }

    @NonNull public static AppIcon now(@NonNull Context c) { return of(SharedPreferencesManager.getInstance(c).getCurrentAppIcon()); }

    @NonNull public static AppIcon of(@Nullable String key) {
        for (AppIcon i : values()) if (i.key.equals(key)) return i;
        return JOY;
    }

    @NonNull public static List<AppIcon> offered(@NonNull Context c) {
        String now = now(c).key;
        List<AppIcon> out = new ArrayList<>();
        for (AppIcon i : values()) if (AppIconChoices.isOffered(i.key, now)) out.add(i);
        return out;
    }

    @NonNull public ComponentName door(@NonNull Context c) {
        return new ComponentName(c, "com.fadcam." + door);
    }

    /** The name under it on the home screen, from the manifest: what the phone itself will write there. */
    @NonNull public CharSequence label(@NonNull Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            return pm.getActivityInfo(door(c), PackageManager.MATCH_DISABLED_COMPONENTS).loadLabel(pm);
        } catch (PackageManager.NameNotFoundException e) {
            return c.getString(R.string.app_name);
        }
    }

    /** Stand under this one. The new way in opens before the old ones shut: the app is never without one. */
    public void use(@NonNull Context c) {
        PackageManager pm = c.getPackageManager();
        pm.setComponentEnabledSetting(door(c), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        for (AppIcon i : values()) {
            if (i != this) pm.setComponentEnabledSetting(i.door(c), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putString(Constants.PREF_APP_ICON, key).apply();
        new ShortcutsManager(c).refreshShortcuts();
    }
}
