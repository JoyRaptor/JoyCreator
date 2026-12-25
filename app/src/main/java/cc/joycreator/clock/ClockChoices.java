package cc.joycreator.clock;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/** How the person wants the home-screen clock. Kept under the names it always had, so a clock already out there stays as it is. */
public final class ClockChoices {

    /** Ways to write the date, as Android's date patterns. */
    public static final String DATE_FORMAT_DAY_MONTH_YEAR = "dd MMM yyyy", DATE_FORMAT_MONTH_DAY_YEAR = "MMM dd, yyyy",
            DATE_FORMAT_DMY_NUMERIC = "dd/MM/yyyy", DATE_FORMAT_MDY_NUMERIC = "MM/dd/yyyy",
            DATE_FORMAT_FULL_DAY_NO_YEAR = "EEEE, dd MMM", DATE_FORMAT_SHORT_DAY_NO_YEAR = "EEE, dd MMM";

    private final SharedPreferences saved;

    public ClockChoices(@NonNull Context c) { saved = c.getSharedPreferences("widget_clock_prefs", Context.MODE_PRIVATE); }

    public boolean is24HourFormat() { return "24h".equals(saved.getString("time_format", "12h")); }

    public void setTimeFormat(boolean h24) { put("time_format", h24 ? "24h" : "12h"); }

    public boolean showDate() { return saved.getBoolean("show_date", true); }

    public void setShowDate(boolean on) { put("show_date", on); }

    @NonNull public String getDateFormat() { return saved.getString("date_format", DATE_FORMAT_MONTH_DAY_YEAR); }

    public void setDateFormat(@NonNull String to) { put("date_format", to); }

    public boolean showArabicDate() { return saved.getBoolean("show_arabic", true); }

    public void setShowArabicDate(boolean on) { put("show_arabic", on); }

    /** One of {@link IslamicDate}'s. */
    @NonNull public String getArabicDateFormat() { return saved.getString("arabic_date_format", "default"); }

    public void setArabicDateFormat(@NonNull String to) { put("arabic_date_format", to); }

    public boolean hasBlackBackground() { return saved.getBoolean("black_background", false); }

    public void setBlackBackground(boolean on) { put("black_background", on); }

    /** The Joy Creator mark behind the time. */
    public boolean showBranding() { return saved.getBoolean("show_branding", true); }

    public void setBranding(boolean on) { put("show_branding", on); }

    private void put(String key, Object to) {
        SharedPreferences.Editor e = saved.edit();
        if (to instanceof Boolean) e.putBoolean(key, (Boolean) to); else e.putString(key, (String) to);
        e.apply();
    }
}
