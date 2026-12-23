package com.fadcam.fadrec;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The words written into a screen recording: the name, the time and the person's own words, as the stamp page has them. */
public final class ScreenStamp {

    private ScreenStamp() { }

    @NonNull
    public static String words(@NonNull Context c, @NonNull SharedPreferencesManager prefs) {
        String style = prefs.getWatermarkOption();
        if ("no_watermark".equals(style)) return "";
        String own = prefs.getWatermarkCustomText();
        String line = own != null && !own.isEmpty() ? "\n" + own : "";
        String time = new SimpleDateFormat("dd/MMM/yyyy hh:mm:ss a", Locale.ENGLISH).format(new Date());
        if ("timestamp".equals(style)) return time + line;
        String name = c.getString(R.string.watermark_recorded_by);
        return ("badge_fadcam".equals(style) ? name : name + " - " + time) + line;
    }
}
